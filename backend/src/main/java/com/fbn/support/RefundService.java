package com.fbn.support;

import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.booking.BookingEntities.Booking;
import com.fbn.booking.BookingEntities.Payment;
import com.fbn.booking.BookingRepositories.BookingRepository;
import com.fbn.booking.BookingRepositories.PaymentRepository;
import com.fbn.booking.BookingService;
import com.fbn.booking.PaymentGateway;
import com.fbn.booking.PaymentService;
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
import com.fbn.support.SupportEntities.Refund;
import com.fbn.support.SupportEntities.RefundRepository;
import com.fbn.user.RoleName;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Refunds: customer (or staff on their behalf) requests → finance approves (never the requester) → finance processes.
 * Processing posts a reversing revenue entry (Dr Refunds 4900 / Cr money account) and, for gateway payments, calls
 * the gateway refund API. Amounts are bounded by the DB check refunded_amount ≤ amount plus a pending-request check.
 */
@Service
public class RefundService {
    private static final Set<String> GATEWAY_METHODS = Set.of("GATEWAY", "CARD");
    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final BookingRepository bookings;
    private final BookingService bookingService;
    private final CustomerRepository customers;
    private final PaymentGateway gateway;
    private final LedgerService ledger;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final NotificationService notifications;
    private final BlockchainOutboxService outbox;
    private final FbnProperties props;

    public RefundService(RefundRepository refunds, PaymentRepository payments, BookingRepository bookings, BookingService bookingService,
                         CustomerRepository customers, PaymentGateway gateway, LedgerService ledger, NumberGenerator numbers, AuditService audit,
                         NotificationService notifications, BlockchainOutboxService outbox, FbnProperties props) {
        this.refunds = refunds;
        this.payments = payments;
        this.bookings = bookings;
        this.bookingService = bookingService;
        this.customers = customers;
        this.gateway = gateway;
        this.ledger = ledger;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.outbox = outbox;
        this.props = props;
    }

    public record RefundRequest(UUID paymentId, BigDecimal amount, String reason) {}
    public record Decision(boolean approve, String reason) {}
    public record ProcessRequest(String reference) {}

    @Transactional
    public Refund request(RefundRequest r) {
        AuthUser me = CurrentUser.get();
        if (r == null || r.paymentId() == null || r.amount() == null || r.reason() == null || r.reason().isBlank())
            throw ApiException.badRequest("paymentId, amount and reason are required");
        BigDecimal amount = Money.round(r.amount());
        if (amount.signum() <= 0) throw ApiException.badRequest("Refund amount must be positive");
        Payment p = payments.findForUpdate(r.paymentId()).orElseThrow(() -> ApiException.notFound("Payment"));
        Booking b = bookings.findById(p.getBookingId()).orElseThrow();
        bookingService.assertCanAccess(b, me);
        if (!Set.of("SUCCESS", "PARTIALLY_REFUNDED").contains(p.getPaymentStatus())) throw ApiException.rule("Only successful payments can be refunded");
        BigDecimal pending = refunds.findByPaymentId(p.getId()).stream().filter(x -> Set.of("REQUESTED", "APPROVED").contains(x.getRefundStatus()))
                .map(Refund::getRefundAmount).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal refundable = p.getAmount().subtract(p.getRefundedAmount()).subtract(pending);
        if (amount.compareTo(refundable) > 0) throw ApiException.rule("At most ₹" + Money.round(refundable) + " can still be refunded on this payment");
        Refund f = new Refund();
        f.setRefundNumber(numbers.next("RF"));
        f.setPaymentId(p.getId());
        f.setBookingId(b.getId());
        f.setCustomerId(p.getCustomerId());
        f.setRefundAmount(amount);
        f.setRefundReason(r.reason().trim());
        f.setRequestedBy(me.id());
        refunds.save(f);
        audit.log("REFUND_REQUESTED", "Refund", f.getId(), Map.of("payment", p.getPaymentNumber(), "amount", amount));
        notifications.notifyRoles(List.of(RoleName.ACCOUNTANT, RoleName.ADMIN), NotificationType.REFUND_UPDATE, "Refund requested " + f.getRefundNumber(),
                "₹" + amount + " for booking " + b.getBookingNumber(), "/accountant/refunds");
        return f;
    }

    @Transactional
    public Refund decide(UUID id, Decision d) {
        AuthUser me = CurrentUser.get();
        Refund f = refunds.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Refund"));
        if (!"REQUESTED".equals(f.getRefundStatus())) throw ApiException.rule("This refund has already been decided");
        if (f.getRequestedBy().equals(me.id())) throw ApiException.rule("You cannot approve a refund you requested");
        if (customers.findById(f.getCustomerId()).map(c -> me.id().equals(c.getUserId())).orElse(false))
            throw ApiException.rule("You cannot approve a refund to yourself");
        if (d == null) throw ApiException.badRequest("Decision is required");
        if (d.approve()) {
            f.setRefundStatus("APPROVED");
            f.setApprovedBy(me.id());
            f.setApprovedAt(Instant.now());
        } else {
            if (d.reason() == null || d.reason().isBlank()) throw ApiException.badRequest("A rejection reason is required");
            f.setRefundStatus("REJECTED");
            f.setRejectionReason(d.reason());
        }
        audit.log("REFUND_" + f.getRefundStatus(), "Refund", id, Map.of("reason", String.valueOf(d.reason())));
        notifyCustomer(f, "Refund " + f.getRefundStatus().toLowerCase(), d.approve() ? "Your refund of ₹" + f.getRefundAmount() + " was approved."
                : "Your refund was rejected: " + d.reason());
        return f;
    }

    @Transactional
    public Refund process(UUID id, ProcessRequest r) {
        AuthUser me = CurrentUser.get();
        Refund f = refunds.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Refund"));
        if ("PROCESSED".equals(f.getRefundStatus())) throw ApiException.conflict("This refund has already been processed");
        if (!"APPROVED".equals(f.getRefundStatus())) throw ApiException.rule("Refund must be approved before processing");
        Payment p = payments.findForUpdate(f.getPaymentId()).orElseThrow();
        Booking b = bookings.findForUpdate(f.getBookingId()).orElseThrow();
        if (p.getRefundedAmount().add(f.getRefundAmount()).compareTo(p.getAmount()) > 0) throw ApiException.rule("Refund exceeds the payment amount");
        String reference = r == null ? null : r.reference();
        String method = p.getPaymentMethod();
        if (GATEWAY_METHODS.contains(method) && p.getGatewayReference() != null) {
            try {
                reference = gateway.refund(p.getGatewayReference(), f.getRefundAmount());
            } catch (Exception e) {
                f.setRefundStatus("FAILED");
                f.setRejectionReason("Gateway refund failed: " + e.getMessage());
                audit.log("REFUND_FAILED", "Refund", id, Map.of("error", String.valueOf(e.getMessage())));
                return f;
            }
        }
        if (reference == null || reference.isBlank()) throw ApiException.badRequest("A refund reference (UTR/cheque no.) is required for offline refunds");
        var money = ledger.moneyAccountFor(method);
        String desc = "Refund " + f.getRefundNumber() + " for booking " + b.getBookingNumber();
        var posted = ledger.post(new LedgerService.TxSpec("REFUND", "OUT", f.getRefundAmount(), method, money.financialAccountId(),
                        b.getBusinessId(), reference, "REFUND", desc, null, null, Instant.now()),
                desc, LocalDate.now(props.zone()), "Refund", f.getId(),
                List.of(Line.dr(Accounts.REFUNDS, f.getRefundAmount(), b.getBusinessId(), desc),
                        Line.cr(money.ledgerCode(), f.getRefundAmount(), b.getBusinessId(), desc)));
        f.setTransactionId(posted.transactionId());
        f.setRefundReference(reference);
        f.setRefundDate(Instant.now());
        f.setRefundStatus("PROCESSED");
        p.setRefundedAmount(p.getRefundedAmount().add(f.getRefundAmount()));
        p.setPaymentStatus(p.getRefundedAmount().compareTo(p.getAmount()) >= 0 ? "REFUNDED" : "PARTIALLY_REFUNDED");
        b.setAmountRefunded(b.getAmountRefunded().add(f.getRefundAmount()));
        PaymentService.refreshPaymentStatus(b);
        outbox.record("REFUND_PROCESSED", "Refund", f.getId(), Map.of("refundNumber", f.getRefundNumber(),
                "amount", f.getRefundAmount().toPlainString(), "transaction", posted.transactionNumber()));
        audit.log("REFUND_PROCESSED", "Refund", id, Map.of("amount", f.getRefundAmount(), "transaction", posted.transactionNumber(), "by", me.id()));
        notifyCustomer(f, "Refund processed", "₹" + f.getRefundAmount() + " has been refunded (ref " + reference + ").");
        return f;
    }

    private void notifyCustomer(Refund f, String title, String msg) {
        customers.findById(f.getCustomerId()).map(c -> c.getUserId()).filter(Objects::nonNull)
                .ifPresent(uid -> notifications.notify(uid, NotificationType.REFUND_UPDATE, title, msg, "/customer/refunds"));
    }

    @Transactional(readOnly = true)
    public List<Refund> list() {
        AuthUser me = CurrentUser.get();
        if (me.isFinance()) return refunds.findAllByOrderByCreatedAtDesc();
        return customers.findByUserId(me.id()).map(c -> refunds.findByCustomerIdOrderByCreatedAtDesc(c.getId())).orElse(List.of());
    }
}
