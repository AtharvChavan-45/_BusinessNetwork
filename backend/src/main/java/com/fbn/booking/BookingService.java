package com.fbn.booking;

import com.fbn.audit.AuditService;
import com.fbn.booking.BookingEntities.*;
import com.fbn.booking.BookingRepositories.*;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.catalog.CatalogEntities.*;
import com.fbn.catalog.CatalogRepositories.*;
import com.fbn.catalog.CatalogService;
import com.fbn.catalog.PricingCalculator;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.customer.Customer;
import com.fbn.customer.CustomerRepository;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import com.fbn.worker.WorkerEntities.*;
import com.fbn.worker.WorkerRepositories.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Booking engine. Overbooking is prevented by:
 *  1. locking every asset involved (SELECT … FOR UPDATE, deterministic order) for the whole transaction,
 *  2. recomputing availability from committed reservations on the server (never trusting the client),
 *  3. a deferred PostgreSQL constraint trigger that re-checks capacity at COMMIT as a last line of defence.
 */
@Service
public class BookingService {
    private final BookingRepository bookings;
    private final BookingItemRepository items;
    private final BookingAssignmentRepository assignments;
    private final ServiceRepository services;
    private final ServiceAssetRepository serviceAssets;
    private final AssetRepository assets;
    private final ReservationRepository reservations;
    private final CatalogService catalog;
    private final CustomerRepository customers;
    private final BusinessRepository businesses;
    private final WorkerRepository workers;
    private final WorkAssignmentRepository workAssignments;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final NotificationService notifications;
    private final FbnProperties props;

    public BookingService(BookingRepository bookings, BookingItemRepository items, BookingAssignmentRepository assignments,
                          ServiceRepository services, ServiceAssetRepository serviceAssets, AssetRepository assets,
                          ReservationRepository reservations, CatalogService catalog, CustomerRepository customers,
                          BusinessRepository businesses, WorkerRepository workers, WorkAssignmentRepository workAssignments,
                          NumberGenerator numbers, AuditService audit, NotificationService notifications, FbnProperties props) {
        this.bookings = bookings;
        this.items = items;
        this.assignments = assignments;
        this.services = services;
        this.serviceAssets = serviceAssets;
        this.assets = assets;
        this.reservations = reservations;
        this.catalog = catalog;
        this.customers = customers;
        this.businesses = businesses;
        this.workers = workers;
        this.workAssignments = workAssignments;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
    }

    public record ItemRequest(@NotNull UUID serviceId, @Min(1) @Max(100000) int quantity) {}

    public record BookingRequest(UUID customerId, @NotNull Instant serviceStart, @NotNull Instant serviceEnd,
                                 @NotEmpty @Size(max = 10) List<@Valid ItemRequest> items,
                                 @Size(max = 2000) String notes, @Size(max = 500) String eventLocation) {}

    public record QuoteLine(UUID serviceId, String serviceName, PricingCalculator.Price price, int available, Integer maximum, boolean unlimited) {}
    public record Quote(Instant serviceStart, Instant serviceEnd, List<QuoteLine> lines, BigDecimal total, boolean bookable, boolean requiresQuote, String message) {}

    /** Price + live availability, no side effects. */
    @Transactional(readOnly = true)
    public Quote quote(BookingRequest r) {
        validateWindow(r.serviceStart(), r.serviceEnd());
        List<QuoteLine> lines = new ArrayList<>();
        BigDecimal total = Money.ZERO;
        boolean bookable = true, requiresQuote = false;
        UUID businessId = null;
        String message = null;
        for (ItemRequest it : r.items()) {
            ServiceOffering s = activeService(it.serviceId());
            if (businessId == null) businessId = s.getBusinessId();
            else if (!businessId.equals(s.getBusinessId())) throw ApiException.badRequest("All items in one booking must belong to the same business");
            var price = PricingCalculator.price(s, r.serviceStart(), r.serviceEnd(), it.quantity());
            var av = catalog.availability(s.getId(), r.serviceStart(), r.serviceEnd(), null);
            if (!av.unlimited() && av.available() < PricingCalculator.assetSets(s, it.quantity())) {
                bookable = false;
                message = s.getServiceName() + ": only " + av.available() + " available for the selected time";
            }
            requiresQuote |= price.requiresQuote();
            total = total.add(price.subtotal());
            lines.add(new QuoteLine(s.getId(), s.getServiceName(), price, av.unlimited() ? -1 : av.available(), av.maximum(), av.unlimited()));
        }
        return new Quote(r.serviceStart(), r.serviceEnd(), lines, total, bookable, requiresQuote, message);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Booking create(BookingRequest r) {
        AuthUser me = CurrentUser.get();
        Customer customer;
        if (me.isAdmin() && r.customerId() != null) {
            customer = customers.findById(r.customerId()).orElseThrow(() -> ApiException.notFound("Customer"));
        } else {
            customer = customers.findByUserId(me.id()).orElseThrow(() -> ApiException.forbidden("A customer profile is required to book"));
        }
        validateWindow(r.serviceStart(), r.serviceEnd());

        // Resolve services and the assets they consume
        Map<UUID, ServiceOffering> svc = new LinkedHashMap<>();
        UUID businessId = null;
        for (ItemRequest it : r.items()) {
            ServiceOffering s = activeService(it.serviceId());
            if (businessId == null) businessId = s.getBusinessId();
            else if (!businessId.equals(s.getBusinessId())) throw ApiException.badRequest("All items in one booking must belong to the same business");
            svc.put(s.getId(), s);
        }
        Map<UUID, Integer> demandPerAsset = new HashMap<>();
        Map<UUID, List<ServiceAsset>> linksByService = new HashMap<>();
        for (ItemRequest it : r.items()) {
            List<ServiceAsset> links = serviceAssets.findByServiceId(it.serviceId());
            linksByService.put(it.serviceId(), links);
            int sets = PricingCalculator.assetSets(svc.get(it.serviceId()), it.quantity());
            for (ServiceAsset sa : links) demandPerAsset.merge(sa.getAssetId(), sa.getQuantityRequired() * sets, Integer::sum);
        }

        // 1) Lock all involved assets (serialises concurrent bookings of the same assets)
        List<Asset> locked = demandPerAsset.isEmpty() ? List.of() : assets.lockAll(demandPerAsset.keySet());
        // 2) Re-check capacity against committed reservations while holding the locks
        if (!locked.isEmpty()) {
            List<Reservation> existing = reservations.overlapping(demandPerAsset.keySet(), r.serviceStart(), r.serviceEnd());
            for (Asset a : locked) {
                int capacity = "AVAILABLE".equals(a.getStatus()) ? a.getTotalQuantity() : 0;
                int peak = com.fbn.catalog.AvailabilityCalculator.peakUsage(
                        existing.stream().filter(x -> x.getAssetId().equals(a.getId())).toList(), r.serviceStart(), r.serviceEnd());
                int need = demandPerAsset.get(a.getId());
                if (peak + need > capacity) {
                    throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "NOT_AVAILABLE",
                            a.getAssetName() + ": only " + Math.max(0, capacity - peak) + " of " + capacity + " available for the selected time");
                }
            }
        }

        Booking b = new Booking();
        b.setBookingNumber(numbers.next("BK"));
        b.setCustomerId(customer.getId());
        b.setBusinessId(businessId);
        b.setServiceStart(r.serviceStart());
        b.setServiceEnd(r.serviceEnd());
        b.setNotes(r.notes());
        b.setEventLocation(r.eventLocation());
        b.setCreatedBy(me.id());
        b.setTotalAmount(Money.ZERO);
        b.setBookingStatus("PENDING");
        bookings.save(b);

        BigDecimal total = Money.ZERO;
        boolean needsQuote = false;
        for (ItemRequest it : r.items()) {
            ServiceOffering s = svc.get(it.serviceId());
            var price = PricingCalculator.price(s, r.serviceStart(), r.serviceEnd(), it.quantity());
            BookingItem bi = new BookingItem();
            bi.setBookingId(b.getId());
            bi.setServiceId(s.getId());
            bi.setPricingType(s.getPricingType());
            bi.setQuantity(it.quantity());
            bi.setBillableUnits(price.billableUnits());
            bi.setUnitPrice(price.unitPrice());
            bi.setSubtotal(price.subtotal());
            items.save(bi);
            total = total.add(price.subtotal());
            needsQuote |= price.requiresQuote();
            for (ServiceAsset sa : linksByService.get(it.serviceId())) {
                Reservation res = new Reservation();
                res.setAssetId(sa.getAssetId());
                res.setBookingId(b.getId());
                res.setBookingItemId(bi.getId());
                res.setStartTime(r.serviceStart());
                res.setEndTime(r.serviceEnd());
                res.setQuantityReserved(sa.getQuantityRequired() * PricingCalculator.assetSets(svc.get(it.serviceId()), it.quantity()));
                res.setStatus("RESERVED");
                reservations.save(res);
            }
        }
        b.setTotalAmount(total);
        if (needsQuote) b.setBookingStatus("QUOTE_REQUESTED");
        bookings.flush();
        reservations.flush();
        audit.log("BOOKING_CREATED", "Booking", b.getId(), Map.of("number", b.getBookingNumber(), "total", total, "status", b.getBookingStatus()));
        notifications.notifyRoles(List.of(RoleName.ADMIN, RoleName.SUPER_ADMIN), NotificationType.NEW_BOOKING,
                "New booking " + b.getBookingNumber(), customer.getFullName() + " — ₹" + total + " on " + r.serviceStart().atZone(props.zone()).toLocalDate(),
                "/admin/bookings/" + b.getId());
        return b;
    }

    private ServiceOffering activeService(UUID id) {
        ServiceOffering s = services.findById(id).orElseThrow(() -> ApiException.notFound("Service"));
        if (!"ACTIVE".equals(s.getStatus())) throw ApiException.rule(s.getServiceName() + " is not currently offered");
        var b = businesses.findById(s.getBusinessId()).orElseThrow();
        if (!"ACTIVE".equals(b.getStatus())) throw ApiException.rule(b.getBusinessName() + " is not accepting bookings");
        return s;
    }

    private void validateWindow(Instant start, Instant end) {
        if (start == null || end == null || !end.isAfter(start)) throw ApiException.badRequest("End time must be after start time");
        if (start.isBefore(Instant.now().minus(5, ChronoUnit.MINUTES))) throw ApiException.badRequest("Start time must be in the future");
        if (Duration.between(start, end).toMinutes() < 60) throw ApiException.badRequest("Minimum booking duration is 1 hour");
        if (Duration.between(start, end).toDays() > 31) throw ApiException.badRequest("Maximum booking duration is 31 days");
        if (start.isAfter(Instant.now().plus(365, ChronoUnit.DAYS))) throw ApiException.badRequest("Bookings can be made up to 365 days ahead");
    }

    // ------------------------------------------------------------------ lifecycle
    @Transactional
    public Booking setQuote(UUID id, BigDecimal amount) {
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!"QUOTE_REQUESTED".equals(b.getBookingStatus())) throw ApiException.rule("Booking is not awaiting a quote");
        if (amount == null || amount.signum() <= 0) throw ApiException.badRequest("Quote must be positive");
        BigDecimal before = b.getTotalAmount();
        b.setTotalAmount(Money.round(amount));
        b.setBookingStatus("PENDING");
        audit.log("BOOKING_QUOTED", "Booking", id, Map.of("total", before), Map.of("total", b.getTotalAmount()));
        notifyCustomer(b, NotificationType.BOOKING_CONFIRMED, "Quote ready for " + b.getBookingNumber(), "Quoted amount ₹" + b.getTotalAmount());
        return b;
    }

    @Transactional
    public Booking approve(UUID id) {
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!"PENDING".equals(b.getBookingStatus())) throw ApiException.rule("Only pending bookings can be confirmed");
        b.setBookingStatus("CONFIRMED");
        audit.log("BOOKING_CONFIRMED", "Booking", id, null);
        notifyCustomer(b, NotificationType.BOOKING_CONFIRMED, "Booking confirmed: " + b.getBookingNumber(),
                "Your booking on " + b.getServiceStart().atZone(props.zone()).toLocalDate() + " is confirmed.");
        return b;
    }

    @Transactional
    public Booking reject(UUID id, String reason) {
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!Set.of("PENDING", "QUOTE_REQUESTED").contains(b.getBookingStatus())) throw ApiException.rule("Only pending bookings can be rejected");
        if (b.getAmountPaid().signum() > 0) throw ApiException.rule("Booking has payments; cancel it so a refund is raised");
        b.setBookingStatus("REJECTED");
        b.setCancellationReason(reason);
        reservations.releaseForBooking(id);
        audit.log("BOOKING_REJECTED", "Booking", id, Map.of("reason", String.valueOf(reason)));
        notifyCustomer(b, NotificationType.BOOKING_CANCELLED, "Booking not accepted: " + b.getBookingNumber(), String.valueOf(reason));
        return b;
    }

    @Transactional
    public Booking cancel(UUID id, String reason) {
        AuthUser me = CurrentUser.get();
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        assertCanAccess(b, me);
        if (!Set.of("QUOTE_REQUESTED", "PENDING", "CONFIRMED").contains(b.getBookingStatus())) throw ApiException.rule("This booking can no longer be cancelled");
        if (!me.isAdmin() && b.getServiceStart().isBefore(Instant.now())) throw ApiException.rule("Bookings cannot be cancelled after the service has started");
        b.setBookingStatus("CANCELLED");
        b.setCancellationReason(reason);
        reservations.releaseForBooking(id);
        workAssignments.findByBookingId(id).stream().filter(w -> Set.of("ASSIGNED", "IN_PROGRESS").contains(w.getWorkStatus()))
                .forEach(w -> w.setWorkStatus("CANCELLED"));
        assignments.findByBookingId(id).forEach(a -> a.setAssignmentStatus("CANCELLED"));
        audit.log("BOOKING_CANCELLED", "Booking", id, Map.of("reason", String.valueOf(reason), "paid", b.getAmountPaid()));
        notifyCustomer(b, NotificationType.BOOKING_CANCELLED, "Booking cancelled: " + b.getBookingNumber(),
                b.getAmountPaid().subtract(b.getAmountRefunded()).signum() > 0 ? "You can request a refund from your booking page." : "Cancelled.");
        return b;
    }

    @Transactional
    public Booking start(UUID id) {
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!"CONFIRMED".equals(b.getBookingStatus())) throw ApiException.rule("Only confirmed bookings can be started");
        b.setBookingStatus("IN_PROGRESS");
        audit.log("BOOKING_STARTED", "Booking", id, null);
        return b;
    }

    @Transactional
    public Booking complete(UUID id) {
        Booking b = bookings.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!Set.of("CONFIRMED", "IN_PROGRESS").contains(b.getBookingStatus())) throw ApiException.rule("Booking cannot be completed from " + b.getBookingStatus());
        b.setBookingStatus("COMPLETED");
        assignments.findByBookingId(id).forEach(a -> { if ("ASSIGNED".equals(a.getAssignmentStatus())) a.setAssignmentStatus("COMPLETED"); });
        audit.log("BOOKING_COMPLETED", "Booking", id, null);
        notifyCustomer(b, NotificationType.WORK_COMPLETED, "Service completed: " + b.getBookingNumber(), "Thank you for choosing us.");
        return b;
    }

    /** Assigns a worker; creates the worker's work assignment for verification and salary calculation. */
    @Transactional
    public BookingAssignment assignWorker(UUID bookingId, UUID workerId, String description) {
        Booking b = bookings.findForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        if (!Set.of("PENDING", "CONFIRMED", "IN_PROGRESS").contains(b.getBookingStatus())) throw ApiException.rule("Workers can be assigned only to active bookings");
        Worker w = workers.findById(workerId).orElseThrow(() -> ApiException.notFound("Worker"));
        if (!"ACTIVE".equals(w.getStatus())) throw ApiException.rule("Worker is not active");
        if (assignments.existsByBookingIdAndWorkerId(bookingId, workerId)) throw ApiException.conflict("Worker already assigned to this booking");
        BookingAssignment a = new BookingAssignment();
        a.setBookingId(bookingId);
        a.setWorkerId(workerId);
        a.setAssignedBy(CurrentUser.get().id());
        assignments.save(a);
        WorkAssignment wa = new WorkAssignment();
        wa.setWorkerId(workerId);
        wa.setBusinessId(b.getBusinessId());
        wa.setBookingId(bookingId);
        wa.setBookingAssignmentId(a.getId());
        String services = items.findByBookingId(bookingId).stream().map(i -> this.services.findById(i.getServiceId()).map(ServiceOffering::getServiceName).orElse("")).collect(Collectors.joining(", "));
        wa.setWorkDescription(description == null || description.isBlank() ? b.getBookingNumber() + ": " + services : description);
        wa.setWorkDate(LocalDate.ofInstant(b.getServiceStart(), props.zone()));
        wa.setScheduledStart(b.getServiceStart());
        wa.setScheduledEnd(b.getServiceEnd());
        wa.setAssignedBy(CurrentUser.get().id());
        workAssignments.save(wa);
        audit.log("WORKER_ASSIGNED", "Booking", bookingId, Map.of("workerId", workerId, "workAssignmentId", wa.getId()));
        notifications.notify(w.getUserId(), NotificationType.WORKER_ASSIGNED, "New work assigned",
                wa.getWorkDescription() + " on " + wa.getWorkDate(), "/worker/assignments");
        return a;
    }

    public void assertCanAccess(Booking b, AuthUser me) {
        if (me.isFinance()) return;
        Customer c = customers.findById(b.getCustomerId()).orElseThrow();
        if (me.id().equals(c.getUserId())) return;
        if (me.has(RoleName.WORKER)) {
            var w = workers.findByUserId(me.id());
            if (w.isPresent() && assignments.existsByBookingIdAndWorkerId(b.getId(), w.get().getId())) return;
        }
        throw ApiException.forbidden("You do not have access to this booking");
    }

    private void notifyCustomer(Booking b, NotificationType type, String title, String msg) {
        customers.findById(b.getCustomerId()).map(Customer::getUserId)
                .ifPresent(uid -> notifications.notify(uid, type, title, msg, "/customer/bookings/" + b.getId()));
    }
}
