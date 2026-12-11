package com.fbn.seed;

import com.fbn.approval.ApprovalEntities.Approval;
import com.fbn.approval.ApprovalRepositories.ApprovalRepository;
import com.fbn.approval.ApprovalService;
import com.fbn.asset.AssetService;
import com.fbn.auth.AuthDtos;
import com.fbn.auth.AuthService;
import com.fbn.booking.BookingEntities.Booking;
import com.fbn.booking.BookingEntities.Payment;
import com.fbn.booking.BookingService;
import com.fbn.booking.PaymentService;
import com.fbn.business.BusinessEntities.Business;
import com.fbn.business.BusinessEntities.BusinessProposal;
import com.fbn.business.BusinessService;
import com.fbn.catalog.CatalogEntities.Asset;
import com.fbn.catalog.CatalogService;
import com.fbn.closing.ClosingService;
import com.fbn.config.FbnProperties;
import com.fbn.customer.CustomerRepository;
import com.fbn.document.Document;
import com.fbn.document.DocumentService;
import com.fbn.finance.ExpenseEntities.Expense;
import com.fbn.finance.ExpenseService;
import com.fbn.notification.ReminderScheduler;
import com.fbn.salary.SalaryService;
import com.fbn.security.AuthUser;
import com.fbn.security.SystemActor;
import com.fbn.shareholder.ShareEntities.Investment;
import com.fbn.shareholder.ShareEntities.ShareTransaction;
import com.fbn.shareholder.ShareEntities.Shareholder;
import com.fbn.shareholder.ShareRegisterService;
import com.fbn.shareholder.ShareholderDtos;
import com.fbn.support.ComplaintService;
import com.fbn.support.RefundService;
import com.fbn.support.SupportEntities.Complaint;
import com.fbn.support.SupportEntities.Refund;
import com.fbn.user.*;
import com.fbn.worker.WorkerEntities.WorkAssignment;
import com.fbn.worker.WorkerEntities.Worker;
import com.fbn.worker.WorkerService;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Supplier;

/**
 * DEMO SEED DATA — every person, business, amount and document created here is FICTIONAL and clearly labelled "(Demo)".
 * Runs only when fbn.seed-demo-data=true (default only in the dev profile) and only on an empty database.
 *
 * Nothing is inserted behind the application's back: every record is produced through the same services the UI uses
 * (share allotments, weighted shareholder votes, expense approvals, ledger postings, bookings with asset locks, salary
 * maker-checker, refunds...). Activity is therefore dated on the day the seeder runs, except where the real workflow
 * accepts a past date (incorporation-day investments and allotments, attendance, work and expense dates).
 */
@Component
public class DemoDataSeeder {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    public static final String PASSWORD = "Demo@1234";
    public static final String DOMAIN = "@fbn-demo.local";

    private final FbnProperties props;
    private final TransactionTemplate tx;
    private final UserRepository users;
    private final UserRoleRepository userRoles;
    private final PasswordEncoder encoder;
    private final AuthService auth;
    private final UserAdminService userAdmin;
    private final DocumentService documents;
    private final ShareRegisterService register;
    private final ApprovalService approvals;
    private final ApprovalRepository approvalRepo;
    private final BusinessService businesses;
    private final ExpenseService expenses;
    private final AssetService assets;
    private final CatalogService catalog;
    private final WorkerService workers;
    private final SalaryService salaries;
    private final CustomerRepository customers;
    private final BookingService bookings;
    private final PaymentService payments;
    private final RefundService refunds;
    private final ComplaintService complaints;
    private final ClosingService closing;
    private final ReminderScheduler reminders;

    public DemoDataSeeder(FbnProperties props, TransactionTemplate tx, UserRepository users, UserRoleRepository userRoles, PasswordEncoder encoder,
                          AuthService auth, UserAdminService userAdmin, DocumentService documents, ShareRegisterService register,
                          ApprovalService approvals, ApprovalRepository approvalRepo, BusinessService businesses, ExpenseService expenses,
                          AssetService assets, CatalogService catalog, WorkerService workers, SalaryService salaries,
                          CustomerRepository customers, BookingService bookings, PaymentService payments, RefundService refunds,
                          ComplaintService complaints, ClosingService closing, ReminderScheduler reminders) {
        this.props = props;
        this.tx = tx;
        this.users = users;
        this.userRoles = userRoles;
        this.encoder = encoder;
        this.auth = auth;
        this.userAdmin = userAdmin;
        this.documents = documents;
        this.register = register;
        this.approvals = approvals;
        this.approvalRepo = approvalRepo;
        this.businesses = businesses;
        this.expenses = expenses;
        this.assets = assets;
        this.catalog = catalog;
        this.workers = workers;
        this.salaries = salaries;
        this.customers = customers;
        this.bookings = bookings;
        this.payments = payments;
        this.refunds = refunds;
        this.complaints = complaints;
        this.closing = closing;
        this.reminders = reminders;
    }

    // ------------------------------------------------------------------ state
    private UUID superAdmin, admin, accountant, accountant2;
    private final List<UUID> friends = new ArrayList<>();          // F1..F4 user ids
    private final List<Shareholder> holders = new ArrayList<>();   // F1..F4 shareholders
    private final List<Business> biz = new ArrayList<>();
    private final Map<String, Asset> assetByKey = new LinkedHashMap<>();
    private final Map<String, UUID> serviceByKey = new LinkedHashMap<>();
    private final List<Worker> workerList = new ArrayList<>();
    private final List<UUID> customerUsers = new ArrayList<>();
    private LocalDate today;
    private LocalDate incorporation;

    @EventListener(ApplicationReadyEvent.class)
    @Order(100)
    public void onReady() {
        if (!props.seedDemoData()) return;
        if (users.findByEmailIgnoreCase("superadmin" + DOMAIN).isPresent()) {
            log.info("Demo data already present — skipping seed");
            return;
        }
        if (users.count() > 1 + userRoles.countByRole_RoleName(RoleName.SUPER_ADMIN)) {
            log.warn("Database already has users; demo seed skipped to avoid mixing fictional data with real records");
            return;
        }
        long started = System.currentTimeMillis();
        log.info("Seeding FICTIONAL demo data through the application workflows ...");
        try {
            seed();
            log.info("Demo data seeded in {} ms. Log in with any *{} account (password: DEMO_PASSWORD if set, otherwise the local demo password)", System.currentTimeMillis() - started, DOMAIN);
        } catch (Exception e) {
            log.error("Demo seed failed part-way. Reset the database (scripts/reset-db.sh) and restart to seed again.", e);
        }
    }

    void seed() {
        today = LocalDate.now(props.zone());
        incorporation = today.withDayOfMonth(1).minusMonths(2);
        seedPeople();
        seedShareCapital();
        seedBusinesses();
        seedAssetsAndServices();
        seedWorkers();
        seedCustomers();
        seedBookings();
        seedOperatingExpenses();
        seedWorkAttendanceAndSalaries();
        seedSupport();
        seedGovernance();
        as(accountant, () -> closing.close(YearMonth.from(today).minusMonths(1), "MANUAL"));
        SystemActor.run(reminders::runDaily);
    }

    // ------------------------------------------------------------------ people
    private void seedPeople() {
        superAdmin = tx.execute(s -> {
            User u = new User();
            u.setFullName("Sanjay Kulkarni (Demo Super Admin)");
            u.setEmail("superadmin" + DOMAIN);
            u.setPhone("9000000001");
            u.setPasswordHash(encoder.encode(PASSWORD));
            u.setStatus(UserStatus.ACTIVE);
            users.save(u);
            auth.grant(u.getId(), RoleName.SUPER_ADMIN, null);
            return u.getId();
        });
        admin = as(superAdmin, () -> userAdmin.create(new UserAdminService.CreateUserRequest("Meera Joshi (Demo Admin)", "admin" + DOMAIN,
                "9000000002", PASSWORD, Set.of(RoleName.ADMIN))).id());
        accountant = as(superAdmin, () -> userAdmin.create(new UserAdminService.CreateUserRequest("Prakash Deshmukh (Demo Accountant)",
                "accountant" + DOMAIN, "9000000003", PASSWORD, Set.of(RoleName.ACCOUNTANT))).id());
        accountant2 = as(superAdmin, () -> userAdmin.create(new UserAdminService.CreateUserRequest("Kavita Naik (Demo Accountant 2)",
                "accountant2" + DOMAIN, "9000000004", PASSWORD, Set.of(RoleName.ACCOUNTANT))).id());
        String[] names = {"Arjun Patil (Demo F1)", "Bhavna Shinde (Demo F2)", "Chetan More (Demo F3)", "Deepak Jadhav (Demo F4)"};
        for (int i = 0; i < 4; i++) {
            int n = i;
            friends.add(as(superAdmin, () -> userAdmin.create(new UserAdminService.CreateUserRequest(names[n], "f" + (n + 1) + DOMAIN,
                    "90000000" + (11 + n), PASSWORD, Set.of())).id()));
        }
    }

    // ------------------------------------------------------------------ share capital (subscriber shares at incorporation)
    private void seedShareCapital() {
        Document moa = as(admin, () -> pdfDoc(admin, "MEMORANDUM_OF_ASSOCIATION", "DEMO Memorandum of Association (fictional)",
                "Company", props.companyId(), "SHAREHOLDERS", incorporation, null));
        as(admin, () -> pdfDoc(admin, "CERTIFICATE_OF_INCORPORATION", "DEMO Certificate of Incorporation (fictional)",
                "Company", props.companyId(), "SHAREHOLDERS", incorporation, null));
        long[] amounts = {200_000, 300_000, 100_000, 400_000};
        List<ShareTransaction> pending = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            UUID userId = friends.get(i);
            Shareholder sh = as(admin, () -> register.register(new ShareholderDtos.RegisterShareholderRequest(userId, incorporation,
                    null, "Demo address, Sangli district (fictional)", "INDIVIDUAL")));
            holders.add(sh);
            BigDecimal amount = BigDecimal.valueOf(amounts[i]);
            Instant when = incorporation.atTime(11, 0).atZone(props.zone()).toInstant();
            int idx = i;
            Investment inv = as(accountant, () -> register.recordInvestment(new ShareholderDtos.InvestmentRequest(sh.getId(),
                    "SHARE_APPLICATION_MONEY", amount, "BANK_TRANSFER", "DEMO-NEFT-00" + (idx + 1), when, "Demo subscription money")));
            pending.add(as(admin, () -> register.requestAllotment(new ShareholderDtos.AllotmentRequest(sh.getId(), null,
                    amount.longValue() / 10, new BigDecimal("10.00"), inv.getId(), "Subscriber shares (demo)"))));
        }
        for (ShareTransaction t : pending) {
            as(admin, () -> register.recordAllotment(t.getId(), new ShareholderDtos.RecordAllotmentRequest(incorporation, moa.getId(), null)));
        }
    }

    // ------------------------------------------------------------------ businesses (proposal → weighted vote → establish)
    private record Plan(int proposer, String name, String category, String description, long investment, long revenue, long expenses, int[] voters) {}

    private void seedBusinesses() {
        List<Plan> plans = List.of(
                new Plan(3, "Green Field Tractor Services (Demo)", "Agriculture Equipment Rental",
                        "Tractor ploughing, rotavator and trolley transport for village farmers.", 465_000, 90_000, 35_000, new int[]{3, 1, 0, 2}),
                new Plan(1, "Shubh Mangal Tent & Decor (Demo)", "Event Services",
                        "Tents, chairs, sound and lighting for weddings and village functions.", 174_000, 70_000, 25_000, new int[]{1, 3, 2}),
                new Plan(0, "Sahyadri Water Tanker (Demo)", "Transport",
                        "5,000 litre water tanker for farms, construction sites and events.", 120_000, 40_000, 15_000, new int[]{2, 3, 1}),
                new Plan(2, "Annapurna Catering (Demo)", "Food Services",
                        "Catering per plate and event packages.", 24_000, 50_000, 30_000, new int[]{3, 1, 0, 2}),
                new Plan(3, "Gram Seva Generator Rentals (Demo)", "Equipment Rental",
                        "Diesel generators for power cuts, events and farm pumps.", 70_000, 30_000, 10_000, new int[]{3, 2, 0, 1}));
        for (Plan p : plans) {
            BusinessProposal proposal = as(friends.get(p.proposer()), () -> businesses.propose(new BusinessService.ProposalRequest(p.name(), p.category(),
                    p.description(), BigDecimal.valueOf(p.investment()), BigDecimal.valueOf(p.revenue()), BigDecimal.valueOf(p.expenses()))));
            voteUntilDecided(proposal.getApprovalId(), p.voters(), "APPROVE");
            biz.add(as(admin, () -> businesses.establish(proposal.getId(), new BusinessService.EstablishRequest(incorporation.plusDays(20), null))));
        }
    }

    // ------------------------------------------------------------------ assets (approved purchase expense → asset) and services
    private record AssetPlan(String key, int business, String name, String category, int qty, long price, String reg, int lifeMonths,
                             LocalDate nextMaintenance, LocalDate insuranceExpiry) {}

    private void seedAssetsAndServices() {
        List<AssetPlan> plans = List.of(
                new AssetPlan("tractor", 0, "Tractor 45 HP (Demo)", "VEHICLE", 1, 360_000, "MH10DEMO01", 120, today.plusDays(5), today.plusDays(20)),
                new AssetPlan("rotavator", 0, "Rotavator 6 ft (Demo)", "EQUIPMENT", 2, 45_000, null, 96, null, null),
                new AssetPlan("trolley", 0, "Tractor trolley 3 ton (Demo)", "VEHICLE", 2, 60_000, null, 120, null, null),
                new AssetPlan("tent", 1, "Wedding tent 20x40 ft (Demo)", "EVENT_EQUIPMENT", 10, 80_000, null, 60, today.plusDays(30), null),
                new AssetPlan("chairs", 1, "Plastic chairs (Demo)", "FURNITURE", 500, 50_000, null, 48, null, null),
                new AssetPlan("sound", 1, "Sound system 2 kW (Demo)", "ELECTRONICS", 2, 24_000, null, 60, null, null),
                new AssetPlan("lights", 1, "Decorative lighting set (Demo)", "ELECTRONICS", 4, 20_000, null, 36, null, null),
                new AssetPlan("tanker", 2, "Water tanker 5000 L (Demo)", "VEHICLE", 1, 120_000, "MH10DEMO02", 120, today.plusDays(40), today.plusDays(90)),
                new AssetPlan("utensils", 3, "Catering utensil set (Demo)", "KITCHEN_EQUIPMENT", 3, 24_000, null, 60, null, null),
                new AssetPlan("generator", 4, "Diesel generator 15 kVA (Demo)", "EQUIPMENT", 2, 70_000, null, 96, today.plusDays(3), today.plusDays(25)));
        for (AssetPlan a : plans) {
            UUID businessId = biz.get(a.business()).getId();
            BigDecimal price = BigDecimal.valueOf(a.price());
            Document quote = as(accountant, () -> pdfDoc(accountant, "QUOTATION", "DEMO quotation — " + a.name(), "Business", businessId, "ADMINS", today, null));
            Expense e = as(accountant, () -> expenses.request(new ExpenseService.ExpenseRequest(businessId, "ASSET_PURCHASE", "Purchase " + a.name(),
                    "Demo Vendor Traders (fictional)", price, quote.getId(), today)));
            if ("SHAREHOLDER_VOTE".equals(e.getApprovalMode())) voteUntilDecided(e.getApprovalId(), new int[]{3, 1, 0, 2}, "APPROVE");
            else as(admin, () -> expenses.decideDelegated(e.getId(), new ExpenseService.DecisionRequest(true, null, "Within delegated limit")));
            as(accountant, () -> expenses.pay(e.getId(), new ExpenseService.PayRequest("BANK_TRANSFER", "DEMO-NEFT-A" + a.key().toUpperCase(), null)));
            Asset asset = as(admin, () -> assets.create(new AssetService.AssetRequest(businessId, a.name(), a.category(), a.qty(), a.reg(), today, price,
                    "COMPANY_OWNED", "Friends Business Network Pvt Ltd (Demo)", "NEW", a.insuranceExpiry() == null ? null : "DEMO-POL-" + a.key().toUpperCase(),
                    a.insuranceExpiry(), a.lifeMonths(), price.multiply(new BigDecimal("0.10")), a.nextMaintenance(), e.getId(), null, null, null)));
            assetByKey.put(a.key(), asset);
            if (a.insuranceExpiry() != null) {
                as(admin, () -> pdfDoc(admin, "VEHICLE_INSURANCE", "DEMO insurance policy — " + a.name(), "Asset", asset.getId(), "ADMINS",
                        a.insuranceExpiry().minusYears(1), a.insuranceExpiry()));
            }
        }
        // 15 services covering all seven pricing models
        svc("ploughing", 0, "Tractor ploughing with rotavator (Demo)", "HOURLY", r -> r.hourly = 900, link("tractor", 1), link("rotavator", 1));
        svc("tractorDay", 0, "Tractor full-day hire (Demo)", "FULL_DAY", r -> r.fullDay = 6500, link("tractor", 1));
        svc("trolley", 0, "Tractor-trolley transport (Demo)", "PER_TRIP", r -> r.trip = 800, link("tractor", 1), link("trolley", 1));
        svc("wedding", 1, "Wedding tent package (Demo)", "PER_EVENT", r -> r.event = 25000, link("tent", 5), link("chairs", 200), link("sound", 1), link("lights", 2));
        svc("chairs", 1, "Chair rental (Demo)", "PER_QUANTITY", r -> { r.unit = 15; r.min = 50; r.label = "chair"; }, link("chairs", 1));
        svc("smallTent", 1, "Small tent, half day (Demo)", "HALF_DAY", r -> r.halfDay = 3000, link("tent", 1));
        svc("stage", 1, "Custom stage decoration (Demo)", "CUSTOM", r -> r.note = "Quoted after a site visit", link("lights", 2));
        svc("tankerTrip", 2, "Water tanker trip 5000 L (Demo)", "PER_TRIP", r -> r.trip = 1200, link("tanker", 1));
        svc("tankerDay", 2, "Water tanker full day (Demo)", "FULL_DAY", r -> r.fullDay = 7000, link("tanker", 1));
        svc("plates", 3, "Catering per plate (Demo)", "PER_QUANTITY", r -> { r.unit = 180; r.min = 25; r.label = "plate"; });
        svc("cateringEvent", 3, "Catering event package, 100 guests (Demo)", "PER_EVENT", r -> r.event = 15000, link("utensils", 1));
        svc("snacks", 3, "Snacks counter, half day (Demo)", "HALF_DAY", r -> r.halfDay = 4000, link("utensils", 1));
        svc("genHour", 4, "Generator hourly (Demo)", "HOURLY", r -> r.hourly = 500, link("generator", 1));
        svc("genHalf", 4, "Generator half day (Demo)", "HALF_DAY", r -> r.halfDay = 2200, link("generator", 1));
        svc("genDay", 4, "Generator full day (Demo)", "FULL_DAY", r -> r.fullDay = 4000, link("generator", 1));
        // generator unit 2 is blocked for servicing next week (GREY / YELLOW calendar days)
        Instant blockStart = at(today.plusDays(7), 0), blockEnd = at(today.plusDays(8), 0);
        as(admin, () -> assets.block(assetByKey.get("generator").getId(), new AssetService.BlockRequest(blockStart, blockEnd, 2, "Annual servicing (demo)")));
    }

    private static final class Rates { Integer hourly, halfDay, fullDay, trip, event, unit, min; String label, note; }

    private CatalogService.AssetLink link(String assetKey, int qty) { return new CatalogService.AssetLink(assetByKey.get(assetKey).getId(), qty); }

    private void svc(String key, int business, String name, String pricing, java.util.function.Consumer<Rates> rates, CatalogService.AssetLink... links) {
        Rates r = new Rates();
        rates.accept(r);
        var req = new CatalogService.ServiceRequest(biz.get(business).getId(), name, name.replace(" (Demo)", "") + " — fictional demo service.", pricing,
                bd(r.hourly), bd(r.halfDay), bd(r.fullDay), bd(r.trip), bd(r.event), bd(r.unit), r.note, r.min, r.label, "ACTIVE", List.of(links));
        serviceByKey.put(key, as(admin, () -> catalog.save(null, req)).getId());
    }

    private static BigDecimal bd(Integer v) { return v == null ? null : BigDecimal.valueOf(v); }

    // ------------------------------------------------------------------ workers (six salary models; F3 is also a worker)
    private void seedWorkers() {
        record W(String name, int business, String designation, String employment, String salaryType, long rate, Integer commission) {}
        List<W> list = List.of(
                new W("Ravi Pawar (Demo)", 0, "Tractor operator", "FULL_TIME", "HOURLY", 150, null),
                new W("Suresh Gaikwad (Demo)", 0, "Field helper", "DAILY_WAGE", "DAILY", 600, null),
                new W("Anita Kamble (Demo)", 1, "Tent supervisor", "FULL_TIME", "MONTHLY", 15000, null),
                new W("Mahesh Salunkhe (Demo)", 1, "Decoration helper", "CONTRACT", "PER_EVENT", 1200, null),
                new W("Ganesh Chavan (Demo)", 2, "Tanker driver", "CONTRACT", "PER_TRIP", 300, null),
                new W("Lata Sawant (Demo)", 3, "Cook", "DAILY_WAGE", "DAILY", 800, null),
                new W("Nilesh Kadam (Demo)", 3, "Catering sales", "PART_TIME", "COMMISSION", 0, 5),
                new W("Vijay Shirke (Demo)", 4, "Generator operator", "FULL_TIME", "HOURLY", 120, null),
                new W("Pooja Mane (Demo)", 4, "Technician", "FULL_TIME", "MONTHLY", 12000, null));
        for (int i = 0; i < list.size(); i++) {
            W w = list.get(i);
            int n = i;
            workerList.add(as(admin, () -> workers.onboard(new WorkerService.WorkerRequest(null, w.name(), "worker" + (n + 1) + DOMAIN,
                    "90000001" + String.format("%02d", n + 1), PASSWORD, biz.get(w.business()).getId(), w.designation(), incorporation.plusDays(25),
                    w.employment(), w.salaryType(), BigDecimal.valueOf(w.rate()), w.commission() == null ? null : BigDecimal.valueOf(w.commission()),
                    new BigDecimal("1.5"), new BigDecimal("8"), null, "ACTIVE"))));
        }
        // multi-role: shareholder F3 also works part-time as an event coordinator
        workerList.add(as(admin, () -> workers.onboard(new WorkerService.WorkerRequest(friends.get(2), null, null, null, null, biz.get(1).getId(),
                "Event coordinator", incorporation.plusDays(25), "PART_TIME", "PER_EVENT", new BigDecimal("1500"), null,
                new BigDecimal("1.5"), new BigDecimal("8"), null, "ACTIVE"))));
    }

    // ------------------------------------------------------------------ customers (self sign-up)
    private void seedCustomers() {
        String[] names = {"Rahul Thorat", "Sneha Bhosale", "Amit Yadav", "Priya Nikam", "Kiran Lokhande",
                "Sunita Pathak", "Rohit Ingale", "Asha Kale", "Manoj Dhumal", "Neha Wagh"};
        String[] villages = {"Kavathe", "Islampur", "Ashta", "Peth", "Walwa", "Tasgaon", "Miraj", "Palus", "Kundal", "Vita"};
        for (int i = 0; i < names.length; i++) {
            var view = auth.signup(new AuthDtos.SignupRequest(names[i] + " (Demo)", "customer" + (i + 1) + DOMAIN,
                    "90000002" + String.format("%02d", i + 1), PASSWORD, villages[i] + " village (demo address)"));
            customerUsers.add(view.id());
        }
    }

    // ------------------------------------------------------------------ 20 bookings with payments, assignments, a refund
    private void seedBookings() {
        Instant now = Instant.now().plus(2, ChronoUnit.MINUTES);
        // 5 bookings running today, completed and fully paid (revenue)
        completedToday(0, "ploughing", now, now.plus(3, ChronoUnit.HOURS), 1, "CASH", 0);
        completedToday(1, "tankerTrip", now, now.plus(2, ChronoUnit.HOURS), 2, "UPI", 4);
        completedToday(2, "genHour", now, now.plus(4, ChronoUnit.HOURS), 1, "UPI", 7);
        completedToday(3, "plates", now, now.plus(3, ChronoUnit.HOURS), 120, "BANK_TRANSFER", 6);
        completedToday(4, "chairs", now, now.plus(5, ChronoUnit.HOURS), 150, "CASH", 3);

        // 9 confirmed upcoming bookings (some fully paid, some with an advance)
        UUID wedding = confirmed(5, "wedding", at(today.plusDays(5), 10), at(today.plusDays(6), 10), 1, "BANK_TRANSFER", true);
        confirmed(6, "tractorDay", at(today.plusDays(3), 6), at(today.plusDays(3), 20), 1, "UPI", true);     // tractor fully booked → RED
        confirmed(7, "smallTent", at(today.plusDays(5), 9), at(today.plusDays(5), 13), 2, "CASH", false);    // tents partially used → YELLOW
        confirmed(8, "tankerDay", at(today.plusDays(4), 7), at(today.plusDays(4), 19), 1, "UPI", false);
        confirmed(9, "cateringEvent", at(today.plusDays(6), 11), at(today.plusDays(6), 16), 1, "BANK_TRANSFER", false);
        confirmed(0, "genDay", at(today.plusDays(9), 8), at(today.plusDays(9), 20), 1, "CASH", true);
        confirmed(1, "trolley", at(today.plusDays(10), 8), at(today.plusDays(10), 12), 3, "UPI", false);
        confirmed(2, "snacks", at(today.plusDays(12), 15), at(today.plusDays(12), 19), 1, "CASH", false);
        confirmed(3, "chairs", at(today.plusDays(15), 9), at(today.plusDays(15), 21), 300, "UPI", true);
        UUID tentSupervisor = workerList.get(2).getId(), decor = workerList.get(3).getId(), coordinator = workerList.get(9).getId();
        as(admin, () -> bookings.assignWorker(wedding, tentSupervisor, "Tent erection and supervision"));
        as(admin, () -> bookings.assignWorker(wedding, decor, "Decoration"));
        as(admin, () -> bookings.assignWorker(wedding, coordinator, "Event coordination"));

        // 3 pending (awaiting admin confirmation)
        create(4, "genHalf", at(today.plusDays(11), 9), at(today.plusDays(11), 13), 1, "Village panchayat meeting");
        create(5, "ploughing", at(today.plusDays(8), 7), at(today.plusDays(8), 11), 1, "Field near the canal");
        create(6, "tankerTrip", at(today.plusDays(13), 8), at(today.plusDays(13), 10), 1, "Farm pond refill");

        // 1 custom quote requested
        create(7, "stage", at(today.plusDays(20), 10), at(today.plusDays(20), 22), 1, "Stage for a school annual day");

        // 2 cancelled: one unpaid, one paid with a processed refund
        Booking c1 = create(8, "smallTent", at(today.plusDays(18), 9), at(today.plusDays(18), 13), 1, "Cancelled — plans changed");
        as(customerUsers.get(8), () -> bookings.cancel(c1.getId(), "Plans changed (demo)"));
        Booking c2 = create(9, "genDay", at(today.plusDays(16), 8), at(today.plusDays(16), 20), 1, "Cancelled after advance");
        as(admin, () -> bookings.approve(c2.getId()));
        Payment p = pay(c2, new BigDecimal("1000.00"), "UPI");
        as(customerUsers.get(9), () -> bookings.cancel(c2.getId(), "Function postponed (demo)"));
        Refund rf = as(customerUsers.get(9), () -> refunds.request(new RefundService.RefundRequest(p.getId(), new BigDecimal("1000.00"), "Function postponed")));
        as(accountant, () -> refunds.decide(rf.getId(), new RefundService.Decision(true, null)));
        as(accountant2, () -> refunds.process(rf.getId(), new RefundService.ProcessRequest("DEMO-UPI-REFUND-0001")));
    }

    private Booking create(int customer, String service, Instant start, Instant end, int qty, String notes) {
        return as(customerUsers.get(customer), () -> bookings.create(new BookingService.BookingRequest(null, start, end,
                List.of(new BookingService.ItemRequest(serviceByKey.get(service), qty)), notes + " (demo)", "Demo location")));
    }

    private UUID confirmed(int customer, String service, Instant start, Instant end, int qty, String method, boolean full) {
        Booking b = create(customer, service, start, end, qty, "Upcoming booking");
        as(admin, () -> bookings.approve(b.getId()));
        BigDecimal amount = full ? b.getTotalAmount() : b.getTotalAmount().multiply(new BigDecimal("0.30")).setScale(0, java.math.RoundingMode.HALF_UP).setScale(2);
        if (amount.signum() > 0) pay(b, amount, method);
        return b.getId();
    }

    private void completedToday(int customer, String service, Instant start, Instant end, int qty, String method, int workerIdx) {
        Booking b = create(customer, service, start, end, qty, "Completed today");
        as(admin, () -> bookings.approve(b.getId()));
        as(admin, () -> bookings.assignWorker(b.getId(), workerList.get(workerIdx).getId(), "Service delivery"));
        as(admin, () -> bookings.start(b.getId()));
        as(admin, () -> bookings.complete(b.getId()));
        pay(b, b.getTotalAmount(), method);
    }

    private Payment pay(Booking b, BigDecimal amount, String method) {
        return as(accountant, () -> payments.recordOffline(b.getId(), new PaymentService.OfflinePaymentRequest(amount, method,
                "DEMO-" + method + "-" + b.getBookingNumber()), "demo-" + b.getBookingNumber() + "-" + amount.toPlainString()));
    }

    // ------------------------------------------------------------------ operating expenses (delegated, voted, rejected, pending)
    private void seedOperatingExpenses() {
        record E(int business, String category, String description, long amount, String outcome) {}
        List<E> list = List.of(
                new E(0, "FUEL", "Diesel for tractor (demo)", 3500, "PAID"),
                new E(2, "FUEL", "Diesel for water tanker (demo)", 2800, "PAID"),
                new E(1, "SUPPLIES", "Tent ropes and pegs (demo)", 1800, "PAID"),
                new E(3, "SUPPLIES", "Gas cylinders and spices (demo)", 4200, "PAID"),
                new E(4, "MAINTENANCE", "Generator oil change (demo)", 1500, "PAID"),
                new E(1, "MARKETING", "Wedding season banners and newspaper ads (demo)", 12_000, "VOTED"),
                new E(0, "INSURANCE", "Third-party cover top-up (demo)", 6000, "REJECTED"),
                new E(3, "UTILITIES", "Kitchen electricity bill (demo)", 2300, "PENDING"));
        for (E e : list) {
            Expense x = as(accountant, () -> expenses.request(new ExpenseService.ExpenseRequest(biz.get(e.business()).getId(), e.category(), e.description(),
                    "Demo Supplier (fictional)", BigDecimal.valueOf(e.amount()), null, today)));
            switch (e.outcome()) {
                case "PAID" -> {
                    as(admin, () -> expenses.decideDelegated(x.getId(), new ExpenseService.DecisionRequest(true, null, "OK")));
                    // small bills in cash, larger ones by bank transfer, so no demo money account goes negative
                    String method = e.amount() <= 2000 ? "CASH" : "BANK_TRANSFER";
                    as(accountant, () -> expenses.pay(x.getId(), new ExpenseService.PayRequest(method, "DEMO-" + method + "-" + x.getExpenseNumber(), null)));
                }
                case "VOTED" -> {
                    voteUntilDecided(x.getApprovalId(), new int[]{1, 3, 0}, "APPROVE");
                    as(accountant, () -> expenses.pay(x.getId(), new ExpenseService.PayRequest("BANK_TRANSFER", "DEMO-NEFT-" + x.getExpenseNumber(), null)));
                }
                case "REJECTED" -> as(admin, () -> expenses.decideDelegated(x.getId(), new ExpenseService.DecisionRequest(false, null,
                        "Already covered by the existing policy (demo)")));
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------ attendance, work, salaries (maker-checker)
    private void seedWorkAttendanceAndSalaries() {
        LocalDate from = today.minusDays(14), to = today.minusDays(1);
        Set<String> attendanceTypes = Set.of("HOURLY", "DAILY", "MONTHLY");
        for (Worker w : workerList) {
            if (!attendanceTypes.contains(w.getSalaryType())) continue;
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                LocalDate day = d;
                String status = d.getDayOfWeek() == DayOfWeek.SUNDAY ? "HOLIDAY"
                        : (d.getDayOfMonth() + w.getEmployeeCode().hashCode()) % 11 == 0 ? "ABSENT"
                        : (d.getDayOfMonth() + w.getEmployeeCode().hashCode()) % 7 == 0 ? "HALF_DAY" : "PRESENT";
                Instant in = "PRESENT".equals(status) || "HALF_DAY".equals(status) ? at(day, 9) : null;
                Instant out = "PRESENT".equals(status) ? at(day, d.getDayOfWeek() == DayOfWeek.SATURDAY ? 19 : 17).plus(30, ChronoUnit.MINUTES)
                        : "HALF_DAY".equals(status) ? at(day, 13) : null;
                as(admin, () -> workers.record(new WorkerService.AttendanceRequest(w.getId(), day, in, out, status, "Demo attendance")));
            }
        }
        // output-based workers: assignments in the period, submitted by the worker and verified by the admin
        for (Worker w : workerList) {
            if (attendanceTypes.contains(w.getSalaryType())) continue;
            for (int kk = 0; kk < 3; kk++) {
                final int k = kk;
                LocalDate day = from.plusDays(2 + k * 4L);
                WorkAssignment wa = as(admin, () -> workers.createAssignment(new WorkerService.ManualAssignmentRequest(w.getId(), w.getBusinessId(),
                        "Demo work item " + (k + 1), day)));
                int trips = "PER_TRIP".equals(w.getSalaryType()) ? 3 + k : 0;
                int events = "PER_EVENT".equals(w.getSalaryType()) ? 1 : 0;
                BigDecimal revenue = "COMMISSION".equals(w.getSalaryType()) ? BigDecimal.valueOf(18_000L + k * 6000L) : null;
                as(w.getUserId(), () -> workers.submitWork(wa.getId(), new WorkerService.SubmitWorkRequest(new BigDecimal("6"), trips, events, revenue,
                        "Completed (demo)", null)));
                as(admin, () -> workers.verifyWork(wa.getId(), true, null));
            }
        }
        // salaries: prepared by the accountant, approved by the admin (never the preparer or the worker), most paid
        for (int ii = 0; ii < workerList.size(); ii++) {
            final int i = ii;
            Worker w = workerList.get(i);
            var rec = as(accountant, () -> salaries.calculate(new SalaryService.CalculateRequest(w.getId(), from, to,
                    w.getSalaryType().equals("MONTHLY") ? List.of(new SalaryService.Adjustment("Festival bonus (demo)", new BigDecimal("500"))) : List.of(),
                    List.of())));
            if (i == workerList.size() - 1) continue;                    // one left in DRAFT for the demo
            as(admin, () -> salaries.approve(rec.getId()));
            if (i >= 7) continue;                                           // some approved but unpaid
            if (rec.getTotalSalary().signum() > 0)
                as(accountant, () -> salaries.pay(rec.getId(), new SalaryService.PayRequest("BANK_TRANSFER", "DEMO-SAL-" + w.getEmployeeCode())));
        }
    }

    // ------------------------------------------------------------------ complaints
    private void seedSupport() {
        Complaint c = as(customerUsers.get(0), () -> complaints.create(new ComplaintService.CreateRequest("CUSTOMER", "SERVICE_QUALITY",
                "Tractor arrived 30 minutes late (demo)", "The operator arrived late for the ploughing booking. Fictional demo complaint.", "MEDIUM", null)));
        as(admin, () -> complaints.assign(c.getId(), new ComplaintService.AssignRequest(admin)));
        as(admin, () -> complaints.changeStatus(c.getId(), new ComplaintService.StatusRequest("IN_PROGRESS", "Checking with the operator")));
        Complaint c2 = as(customerUsers.get(3), () -> complaints.create(new ComplaintService.CreateRequest("CUSTOMER", "PAYMENT",
                "Receipt not received (demo)", "Paid by bank transfer, please share the receipt. Fictional demo complaint.", "LOW", null)));
        as(admin, () -> complaints.assign(c2.getId(), new ComplaintService.AssignRequest(accountant)));
        as(accountant, () -> complaints.changeStatus(c2.getId(), new ComplaintService.StatusRequest("RESOLVED", "Receipt e-mailed (demo)")));
        as(workerList.get(1).getUserId(), () -> complaints.create(new ComplaintService.CreateRequest("WORKER", "ATTENDANCE_DISPUTE",
                "Half day marked instead of full day (demo)", "Fictional demo dispute about one attendance entry.", "MEDIUM", null)));
    }

    // ------------------------------------------------------------------ open governance items to demo voting
    private void seedGovernance() {
        BusinessProposal pending = as(friends.get(2), () -> businesses.propose(new BusinessService.ProposalRequest("Mobile Flour Mill (Demo)", "Food Services",
                "A van-mounted flour mill visiting villages on fixed days. Fictional demo proposal awaiting votes.",
                new BigDecimal("150000"), new BigDecimal("35000"), new BigDecimal("15000"))));
        voteUntilDecided(pending.getApprovalId(), new int[]{2, 0}, "APPROVE");   // 30% so far — F2 and F4 still to vote
        BusinessProposal rejected = as(friends.get(0), () -> businesses.propose(new BusinessService.ProposalRequest("Drone Spraying Service (Demo)",
                "Agriculture Equipment Rental", "Pesticide spraying by drone. Fictional demo proposal that was voted down.",
                new BigDecimal("450000"), new BigDecimal("60000"), new BigDecimal("30000"))));
        voteUntilDecided(rejected.getApprovalId(), new int[]{0}, "APPROVE");
        voteUntilDecided(rejected.getApprovalId(), new int[]{3}, "REJECT");     // 40% against → 80% unreachable → REJECTED
    }

    // ------------------------------------------------------------------ helpers
    private void voteUntilDecided(UUID approvalId, int[] voters, String choice) {
        for (int f : voters) {
            Approval a = approvalRepo.findById(approvalId).orElseThrow();
            if (!"PENDING".equals(a.getStatus())) return;
            as(friends.get(f), () -> approvals.vote(approvalId, new ApprovalService.VoteRequest(choice, "Demo vote")));
        }
    }

    private Instant at(LocalDate d, int hour) { return d.atTime(hour, 0).atZone(props.zone()).toInstant(); }

    private Document pdfDoc(UUID ownerId, String type, String name, String refType, UUID refId, String access, LocalDate issue, LocalDate expiry) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        com.lowagie.text.Document d = new com.lowagie.text.Document();
        PdfWriter.getInstance(d, out);
        d.open();
        d.add(new Paragraph("DEMO DOCUMENT — FICTIONAL — NOT A LEGAL RECORD"));
        d.add(new Paragraph(name));
        d.add(new Paragraph("Generated by the Friends Business Network demo seeder on " + today + "."));
        d.close();
        return documents.storeAs(principal(ownerId), out.toByteArray(), "application/pdf",
                new DocumentService.UploadMeta(type, name + ".pdf", refType, refId, access, issue, expiry, null));
    }

    private AuthUser principal(UUID userId) {
        User u = users.findById(userId).orElseThrow();
        Set<RoleName> roles = EnumSet.noneOf(RoleName.class);
        roles.addAll(userRoles.findRoleNames(userId));
        return new AuthUser(u.getId(), u.getEmail(), u.getFullName(), roles);
    }

    private <T> T as(UUID userId, Supplier<T> work) {
        AuthUser p = principal(userId);
        var previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p, null,
                    p.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList()));
            return work.get();
        } finally {
            SecurityContextHolder.getContext().setAuthentication(previous);
        }
    }
}
