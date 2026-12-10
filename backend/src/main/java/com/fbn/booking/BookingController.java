package com.fbn.booking;

import com.fbn.booking.BookingEntities.*;
import com.fbn.booking.BookingRepositories.*;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.catalog.CatalogRepositories.ServiceRepository;
import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.customer.CustomerRepository;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.worker.WorkerRepositories.WorkerRepository;
import com.fbn.user.UserRepository;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
public class BookingController {
    private final BookingService service;
    private final PaymentService paymentService;
    private final InvoiceService invoices;
    private final BookingRepository bookings;
    private final BookingItemRepository items;
    private final BookingAssignmentRepository assignments;
    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final BusinessRepository businesses;
    private final ServiceRepository services;
    private final WorkerRepository workers;
    private final UserRepository users;

    public BookingController(BookingService service, PaymentService paymentService, InvoiceService invoices, BookingRepository bookings,
                             BookingItemRepository items, BookingAssignmentRepository assignments, PaymentRepository payments,
                             CustomerRepository customers, BusinessRepository businesses, ServiceRepository services,
                             WorkerRepository workers, UserRepository users) {
        this.service = service;
        this.paymentService = paymentService;
        this.invoices = invoices;
        this.bookings = bookings;
        this.items = items;
        this.assignments = assignments;
        this.payments = payments;
        this.customers = customers;
        this.businesses = businesses;
        this.services = services;
        this.workers = workers;
        this.users = users;
    }

    public record ItemView(UUID serviceId, String serviceName, String pricingType, int quantity, BigDecimal billableUnits,
                           BigDecimal unitPrice, BigDecimal subtotal) {}
    public record AssignmentView(UUID id, UUID workerId, String workerName, String employeeCode, String status, Instant assignedAt) {}
    public record BookingView(UUID id, String bookingNumber, UUID customerId, String customerName, String customerPhone, UUID businessId,
                              String businessName, Instant serviceStart, Instant serviceEnd, BigDecimal totalAmount, BigDecimal amountPaid,
                              BigDecimal amountRefunded, BigDecimal balanceDue, String bookingStatus, String paymentStatus, String notes,
                              String eventLocation, String cancellationReason, Instant createdAt, List<ItemView> items,
                              List<AssignmentView> assignments, List<PaymentService.PaymentView> payments) {}

    BookingView view(Booking b, boolean detail) {
        var c = customers.findById(b.getCustomerId()).orElseThrow();
        String biz = businesses.findById(b.getBusinessId()).map(x -> x.getBusinessName()).orElse("—");
        List<ItemView> iv = items.findByBookingId(b.getId()).stream().map(i -> new ItemView(i.getServiceId(),
                services.findById(i.getServiceId()).map(s -> s.getServiceName()).orElse("—"), i.getPricingType(), i.getQuantity(),
                i.getBillableUnits(), i.getUnitPrice(), i.getSubtotal())).toList();
        List<AssignmentView> av = !detail ? List.of() : assignments.findByBookingId(b.getId()).stream().map(a -> {
            var w = workers.findById(a.getWorkerId()).orElseThrow();
            return new AssignmentView(a.getId(), w.getId(), users.findById(w.getUserId()).map(u -> u.getFullName()).orElse("—"),
                    w.getEmployeeCode(), a.getAssignmentStatus(), a.getAssignedAt());
        }).toList();
        List<PaymentService.PaymentView> pv = !detail ? List.of() : payments.findByBookingIdOrderByCreatedAt(b.getId()).stream().map(paymentService::view).toList();
        return new BookingView(b.getId(), b.getBookingNumber(), c.getId(), c.getFullName(), c.getPhone(), b.getBusinessId(), biz,
                b.getServiceStart(), b.getServiceEnd(), b.getTotalAmount(), b.getAmountPaid(), b.getAmountRefunded(),
                PaymentService.outstanding(b).max(BigDecimal.ZERO), b.getBookingStatus(), b.getPaymentStatus(), b.getNotes(),
                b.getEventLocation(), b.getCancellationReason(), b.getCreatedAt(), iv, av, pv);
    }

    private Booking accessible(UUID id) {
        Booking b = bookings.findById(id).orElseThrow(() -> ApiException.notFound("Booking"));
        service.assertCanAccess(b, CurrentUser.get());
        return b;
    }

    @PostMapping("/bookings/quote")
    public BookingService.Quote quote(@Valid @RequestBody BookingService.BookingRequest r) { return service.quote(r); }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CUSTOMER','ADMIN','SUPER_ADMIN')")
    public BookingView create(@Valid @RequestBody BookingService.BookingRequest r) { return view(service.create(r), true); }

    @GetMapping("/bookings")
    public PageResponse<BookingView> list(@RequestParam(required = false) UUID businessId, @RequestParam(required = false) String status,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                          @RequestParam(required = false) String q, @RequestParam(required = false) UUID customerId,
                                          @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                          @RequestParam(required = false) String sort) {
        AuthUser me = CurrentUser.get();
        UUID cust = customerId;
        if (!me.isFinance()) {
            cust = customers.findByUserId(me.id()).map(c -> c.getId()).orElseThrow(() -> ApiException.forbidden("Not permitted"));
        }
        var p = Pages.of(page, size, sort, Set.of("createdAt", "serviceStart", "totalAmount"), "createdAt");
        return PageResponse.of(bookings.search(cust, businessId, status, from, to, q == null || q.isBlank() ? null : q, p), b -> view(b, false));
    }

    @GetMapping("/bookings/{id}")
    public BookingView get(@PathVariable UUID id) { return view(accessible(id), true); }

    public record ReasonRequest(String reason) {}
    public record QuoteAmount(BigDecimal amount) {}
    public record AssignRequest(UUID workerId, String description) {}

    @PostMapping("/bookings/{id}/quote")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView setQuote(@PathVariable UUID id, @RequestBody QuoteAmount r) { return view(service.setQuote(id, r.amount()), true); }

    @PostMapping("/bookings/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView approve(@PathVariable UUID id) { return view(service.approve(id), true); }

    @PostMapping("/bookings/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView reject(@PathVariable UUID id, @RequestBody ReasonRequest r) { return view(service.reject(id, r.reason()), true); }

    @PostMapping("/bookings/{id}/cancel")
    public BookingView cancel(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest r) {
        return view(service.cancel(id, r == null ? null : r.reason()), true);
    }

    @PostMapping("/bookings/{id}/start")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView start(@PathVariable UUID id) { return view(service.start(id), true); }

    @PostMapping("/bookings/{id}/complete")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView complete(@PathVariable UUID id) { return view(service.complete(id), true); }

    @PostMapping("/bookings/{id}/assignments")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public BookingView assign(@PathVariable UUID id, @RequestBody AssignRequest r) {
        if (r.workerId() == null) throw ApiException.badRequest("workerId is required");
        service.assignWorker(id, r.workerId(), r.description());
        return get(id);
    }

    @PostMapping("/bookings/{id}/payments")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','ACCOUNTANT')")
    public PaymentService.PaymentView recordPayment(@PathVariable UUID id, @Valid @RequestBody PaymentService.OfflinePaymentRequest r,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return paymentService.view(paymentService.recordOffline(id, r, key));
    }

    @PostMapping("/bookings/{id}/pay-online")
    public PaymentService.OnlineOrder payOnline(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return paymentService.initiateOnline(id, key);
    }

    @PostMapping("/payments/{id}/confirm")
    public PaymentService.PaymentView confirm(@PathVariable UUID id, @Valid @RequestBody PaymentService.ConfirmRequest r) {
        return paymentService.view(paymentService.confirmOnline(id, r));
    }

    /** Public (signature-authenticated) gateway webhook. */
    @PostMapping("/payments/webhook/razorpay")
    public java.util.Map<String, String> webhook(@RequestBody String body,
                                                 @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        return java.util.Map.of("result", com.fbn.security.SystemActor.run(() -> paymentService.handleWebhook(body, signature)));
    }

    @PostMapping("/payments/{id}/sandbox-complete")
    public PaymentService.PaymentView sandboxComplete(@PathVariable UUID id) {
        return paymentService.view(paymentService.completeSandbox(id));
    }

    @GetMapping("/payments")
    public PageResponse<PaymentService.PaymentView> paymentList(@RequestParam(required = false) String status,
                                                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        AuthUser me = CurrentUser.get();
        UUID cust = null;
        if (!me.isFinance()) cust = customers.findByUserId(me.id()).map(c -> c.getId()).orElseThrow(() -> ApiException.forbidden("Not permitted"));
        return PageResponse.of(payments.search(cust, status, Pages.of(page, size, null, Set.of("createdAt"), "createdAt")), paymentService::view);
    }

    @GetMapping("/bookings/{id}/invoice")
    public ResponseEntity<byte[]> invoice(@PathVariable UUID id) {
        Booking b = accessible(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("invoice-" + b.getBookingNumber() + ".pdf").build().toString())
                .body(invoices.invoice(b));
    }
}
