package com.fbn.booking;

import com.fbn.audit.AuditService;
import com.fbn.booking.BookingEntities.*;
import com.fbn.booking.BookingRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.config.FbnProperties;
import com.fbn.customer.CustomerRepository;
import com.fbn.finance.Accounts;
import com.fbn.finance.LedgerService;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Customer payments. Every successful payment posts Dr Cash/UPI/Bank/Gateway, Cr Service Revenue in one
 * transaction. Duplicate processing is prevented by idempotency keys (unique), gateway order/payment
 * references (unique) and a row lock on the booking.
 */
@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final BookingRepository bookings;
    private final BookingService bookingService;
    private final CustomerRepository customers;
    private final PaymentGateway gateway;
    private final LedgerService ledger;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final NotificationService notifications;
    private final FbnProperties props;

    public PaymentService(PaymentRepository payments, BookingRepository bookings, BookingService bookingService, CustomerRepository customers,
                          PaymentGateway gateway, LedgerService ledger, NumberGenerator numbers, AuditService audit,
                          NotificationService notifications, FbnProperties props) {
        this.payments = payments;
        this.bookings = bookings;
        this.bookingService = bookingService;
        this.customers = customers;
        this.gateway = gateway;
        this.ledger = ledger;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.props = props;
    }

    public record OfflinePaymentRequest(@NotNull @DecimalMin("1.00") @Digits(integer = 15, fraction = 2) BigDecimal amount,
                                        @NotBlank String paymentMethod, @Size(max = 100) String reference) {}

    public record OnlineOrder(UUID paymentId, String paymentNumber, String gateway, String orderId, String publicKey, long amountPaise,
                              String currency, boolean sandbox) {}

    public record ConfirmRequest(@NotBlank String orderId, @NotBlank String gatewayPaymentId, @NotBlank String signature) {}

    public record PaymentView(UUID id, String paymentNumber, UUID bookingId, String bookingNumber, BigDecimal amount, BigDecimal refundedAmount,
                              String paymentMethod, String gateway, String gatewayReference, String paymentStatus, Instant paymentDate,
                              UUID transactionId, Instant createdAt) {}

    public PaymentView view(Payment p) {
        String bn = bookings.findById(p.getBookingId()).map(Booking::getBookingNumber).orElse(null);
        return new PaymentView(p.getId(), p.getPaymentNumber(), p.getBookingId(), bn, p.getAmount(), p.getRefundedAmount(),
                p.getPaymentMethod(), p.getGateway(), p.getGatewayReference(), p.getPaymentStatus(), p.getPaymentDate(),
                p.getTransactionId(), p.getCreatedAt());
    }

    /** Cash / UPI / bank collected by staff. Idempotency-Key header makes retries safe. */
    @Transactional
    public Payment recordOffline(UUID bookingId, OfflinePaymentRequest r, String idempotencyKey) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Not permitted");
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) throw ApiException.badRequest("Idempotency-Key header is required");
        Optional<Payment> existing = payments.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!existing.get().getBookingId().equals(bookingId)) throw ApiException.conflict("Idempotency key already used for a different payment");
            return existing.get();
        }
        if (!Set.of("CASH", "UPI", "BANK_TRANSFER", "CHEQUE").contains(r.paymentMethod())) throw ApiException.badRequest("Invalid payment method");
        Booking b = bookings.findForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        BigDecimal amount = Money.round(r.amount());
        checkPayable(b, amount);
        Payment p = new Payment();
        p.setPaymentNumber(numbers.next("PAY"));
        p.setBookingId(b.getId());
        p.setCustomerId(b.getCustomerId());
        p.setAmount(amount);
        p.setPaymentMethod(r.paymentMethod());
        p.setGatewayReference(r.reference());
        p.setIdempotencyKey(idempotencyKey);
        p.setReceivedBy(me.id());
        p.setPaymentStatus("CREATED");
        payments.save(p);
        settle(p, b, r.reference());
        return p;
    }

    /** Creates a gateway order for the outstanding balance (customer self-service). */
    @Transactional
    public OnlineOrder initiateOnline(UUID bookingId, String idempotencyKey) {
        AuthUser me = CurrentUser.get();
        Booking b = bookings.findForUpdate(bookingId).orElseThrow(() -> ApiException.notFound("Booking"));
        bookingService.assertCanAccess(b, me);
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? "online-" + UUID.randomUUID() : idempotencyKey;
        Optional<Payment> existing = payments.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            Payment p = existing.get();
            return new OnlineOrder(p.getId(), p.getPaymentNumber(), p.getGateway(), p.getGatewayOrderId(), null,
                    p.getAmount().movePointRight(2).longValueExact(), "INR", "SANDBOX".equals(p.getGateway()));
        }
        BigDecimal outstanding = outstanding(b);
        checkPayable(b, outstanding);
        Payment p = new Payment();
        p.setPaymentNumber(numbers.next("PAY"));
        p.setBookingId(b.getId());
        p.setCustomerId(b.getCustomerId());
        p.setAmount(outstanding);
        p.setPaymentMethod("GATEWAY");
        p.setGateway(gateway.name());
        p.setIdempotencyKey(key);
        p.setPaymentStatus("CREATED");
        PaymentGateway.Order order = gateway.createOrder(p.getPaymentNumber(), outstanding);
        p.setGatewayOrderId(order.orderId());
        payments.save(p);
        audit.log("PAYMENT_INITIATED", "Payment", p.getId(), Map.of("booking", b.getBookingNumber(), "amount", outstanding, "gateway", gateway.name()));
        return new OnlineOrder(p.getId(), p.getPaymentNumber(), gateway.name(), order.orderId(), order.publicKey(), order.amountPaise(), order.currency(), order.sandbox());
    }

    /** Verifies the gateway signature and settles. Safe to call repeatedly (idempotent). */
    @Transactional
    public Payment confirmOnline(UUID paymentId, ConfirmRequest r) {
        Payment p = payments.findForUpdate(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
        Booking b = bookings.findForUpdate(p.getBookingId()).orElseThrow();
        bookingService.assertCanAccess(b, CurrentUser.get());
        if ("SUCCESS".equals(p.getPaymentStatus())) return p;
        if (!"CREATED".equals(p.getPaymentStatus())) throw ApiException.rule("Payment is " + p.getPaymentStatus());
        if (!Objects.equals(p.getGatewayOrderId(), r.orderId())) throw ApiException.badRequest("Order mismatch");
        if (!gateway.verify(r.orderId(), r.gatewayPaymentId(), r.signature())) {
            p.setPaymentStatus("FAILED");
            p.setFailureReason("Signature verification failed");
            audit.log("PAYMENT_SIGNATURE_INVALID", "Payment", p.getId(), Map.of("orderId", r.orderId()));
            return p;
        }
        checkPayable(b, p.getAmount());
        settle(p, b, r.gatewayPaymentId());
        return p;
    }

    /**
     * Server-to-server confirmation from the gateway (Razorpay "payment.captured"/"order.paid"). Covers customers who
     * paid but closed the browser before the client-side confirm call. The HMAC-SHA256 of the raw body must match the
     * X-Razorpay-Signature header using the webhook secret; amount and order must match the stored payment.
     */
    @Transactional
    public String handleWebhook(String rawBody, String signature) {
        String secret = props.payments().razorpayWebhookSecret();
        if (secret == null || secret.isBlank()) throw ApiException.forbidden("Webhooks are not configured");
        if (signature == null || !java.security.MessageDigest.isEqual(com.fbn.common.Hashing.hmacSha256Hex(secret, rawBody)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8), signature.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8)))
            throw ApiException.unauthorized("Invalid webhook signature");
        com.fasterxml.jackson.databind.JsonNode root;
        try {
            root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(rawBody);
        } catch (Exception e) {
            throw ApiException.badRequest("Malformed webhook body");
        }
        String event = root.path("event").asText();
        if (!Set.of("payment.captured", "order.paid").contains(event)) return "ignored";
        var entity = root.path("payload").path("payment").path("entity");
        String orderId = entity.path("order_id").asText(null), gatewayPaymentId = entity.path("id").asText(null);
        long paise = entity.path("amount").asLong(-1);
        if (orderId == null || gatewayPaymentId == null) return "ignored";
        Payment found = payments.findByGatewayAndGatewayOrderId(gateway.name(), orderId).orElse(null);
        if (found == null) return "unknown-order";
        Payment p = payments.findForUpdate(found.getId()).orElseThrow();
        if ("SUCCESS".equals(p.getPaymentStatus())) return "already-settled";
        if (!"CREATED".equals(p.getPaymentStatus())) return "not-settleable";
        if (p.getAmount().movePointRight(2).longValueExact() != paise) {
            audit.log("PAYMENT_WEBHOOK_AMOUNT_MISMATCH", "Payment", p.getId(), Map.of("expectedPaise", p.getAmount().movePointRight(2), "gotPaise", paise));
            return "amount-mismatch";
        }
        Booking b = bookings.findForUpdate(p.getBookingId()).orElseThrow();
        checkPayable(b, p.getAmount());
        settle(p, b, gatewayPaymentId);
        return "settled";
    }

    /** Sandbox only: simulates the customer completing checkout on the gateway page. */
    @Transactional
    public Payment completeSandbox(UUID paymentId) {
        if (!(gateway instanceof PaymentGatewayConfig.Sandbox sandbox)) throw ApiException.rule("Sandbox checkout is disabled because a live gateway is configured");
        Payment p = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
        String[] sig = sandbox.simulateSuccess(p.getGatewayOrderId());
        return confirmOnline(paymentId, new ConfirmRequest(p.getGatewayOrderId(), sig[0], sig[1]));
    }

    private void settle(Payment p, Booking b, String reference) {
        var money = ledger.moneyAccountFor(p.getPaymentMethod());
        String desc = "Payment " + p.getPaymentNumber() + " for booking " + b.getBookingNumber();
        var posted = ledger.post(new LedgerService.TxSpec("INCOME", "IN", p.getAmount(), p.getPaymentMethod(), money.financialAccountId(),
                        b.getBusinessId(), reference, "SERVICE_REVENUE", desc, null, null, Instant.now()),
                desc, LocalDate.now(props.zone()), "Payment", p.getId(),
                List.of(Line.dr(money.ledgerCode(), p.getAmount(), b.getBusinessId(), desc),
                        Line.cr(Accounts.SERVICE_REVENUE, p.getAmount(), b.getBusinessId(), desc)));
        p.setTransactionId(posted.transactionId());
        p.setGatewayReference(reference);
        p.setPaymentStatus("SUCCESS");
        p.setPaymentDate(Instant.now());
        payments.saveAndFlush(p);
        b.setAmountPaid(b.getAmountPaid().add(p.getAmount()));
        refreshPaymentStatus(b);
        audit.log("PAYMENT_RECEIVED", "Payment", p.getId(), Map.of("booking", b.getBookingNumber(), "amount", p.getAmount(),
                "method", p.getPaymentMethod(), "transaction", posted.transactionNumber()));
        customers.findById(b.getCustomerId()).map(c -> c.getUserId()).ifPresent(uid -> notifications.notify(uid, NotificationType.PAYMENT_RECEIVED,
                "Payment received", "₹" + p.getAmount() + " for booking " + b.getBookingNumber(), "/customer/bookings/" + b.getId()));
        notifications.notifyRoles(List.of(RoleName.ACCOUNTANT), NotificationType.PAYMENT_RECEIVED, "Payment " + p.getPaymentNumber(),
                "₹" + p.getAmount() + " via " + p.getPaymentMethod() + " for " + b.getBookingNumber(), "/accountant/transactions");
    }

    public static void refreshPaymentStatus(Booking b) {
        BigDecimal net = b.getAmountPaid().subtract(b.getAmountRefunded());
        if (b.getAmountRefunded().signum() > 0) {
            b.setPaymentStatus(net.signum() == 0 ? "REFUNDED" : "PARTIALLY_REFUNDED");
        } else if (b.getAmountPaid().signum() == 0) {
            b.setPaymentStatus("UNPAID");
        } else {
            b.setPaymentStatus(b.getAmountPaid().compareTo(b.getTotalAmount()) >= 0 ? "PAID" : "PARTIALLY_PAID");
        }
    }

    public static BigDecimal outstanding(Booking b) {
        return Money.round(b.getTotalAmount().subtract(b.getAmountPaid()));
    }

    private void checkPayable(Booking b, BigDecimal amount) {
        if (Set.of("CANCELLED", "REJECTED", "QUOTE_REQUESTED").contains(b.getBookingStatus())) throw ApiException.rule("Payments are not accepted for a " + b.getBookingStatus().toLowerCase() + " booking");
        BigDecimal due = outstanding(b);
        if (due.signum() <= 0) throw ApiException.conflict("This booking is already fully paid");
        if (amount.compareTo(due) > 0) throw ApiException.rule("Amount exceeds the outstanding balance of ₹" + due);
    }
}
