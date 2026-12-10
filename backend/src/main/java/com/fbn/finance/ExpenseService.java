package com.fbn.finance;

import com.fbn.approval.ApprovalDecidedEvent;
import com.fbn.approval.ApprovalEntities.Approval;
import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.common.NumberGenerator;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.config.FbnProperties;
import com.fbn.finance.ExpenseEntities.*;
import com.fbn.finance.ExpenseRepository.ExpenseApprovalRepository;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import jakarta.validation.constraints.*;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Expense authorisation:
 *  amount ≤ delegated limit  → an ADMIN / ACCOUNTANT other than the requester approves (DELEGATED)
 *  amount > delegated limit  → weighted shareholder vote (EXPENSE or ASSET_PURCHASE policy)
 * Money can be paid out only after authorisation; payment posts a balanced journal entry. A blockchain record is
 * evidence of the decision, never a substitute for it.
 */
@Service
public class ExpenseService {
    private static final Set<String> CATEGORIES = Set.of("ASSET_PURCHASE", "MAINTENANCE", "FUEL", "RENT", "UTILITIES", "SUPPLIES",
            "TRANSPORT", "PROFESSIONAL_FEES", "INSURANCE", "MARKETING", "TAXES_AND_FEES", "OTHER");

    private final ExpenseRepository expenses;
    private final ExpenseApprovalRepository decisions;
    private final ApprovalService approvals;
    private final LedgerService ledger;
    private final NumberGenerator numbers;
    private final AuditService audit;
    private final NotificationService notifications;
    private final BusinessRepository businesses;
    private final UserRepository users;
    private final FbnProperties props;

    public ExpenseService(ExpenseRepository expenses, ExpenseApprovalRepository decisions, ApprovalService approvals, LedgerService ledger,
                          NumberGenerator numbers, AuditService audit, NotificationService notifications, BusinessRepository businesses,
                          UserRepository users, FbnProperties props) {
        this.expenses = expenses;
        this.decisions = decisions;
        this.approvals = approvals;
        this.ledger = ledger;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.businesses = businesses;
        this.users = users;
        this.props = props;
    }

    public record ExpenseRequest(UUID businessId, @NotBlank String expenseCategory, @NotBlank @Size(max = 2000) String description,
                                 @Size(max = 150) String vendorName,
                                 @NotNull @DecimalMin("1.00") @Digits(integer = 15, fraction = 2) BigDecimal amount,
                                 UUID quotationDocumentId, LocalDate expenseDate) {}

    public record DecisionRequest(boolean approve, @DecimalMin("0.01") BigDecimal approvedAmount, @Size(max = 2000) String reason) {}

    public record PayRequest(@NotBlank String paymentMethod, @Size(max = 100) String reference, UUID receiptDocumentId) {}

    public record ExpenseView(UUID id, String expenseNumber, UUID businessId, String businessName, String expenseCategory, String description,
                              String vendorName, BigDecimal amount, BigDecimal approvedAmount, String approvalMode, UUID approvalId,
                              String status, String rejectionReason, LocalDate expenseDate, String requestedBy, UUID requestedById,
                              UUID quotationDocumentId, UUID receiptDocumentId, UUID transactionId, UUID assetId, Instant createdAt,
                              String decidedBy) {}

    public ExpenseView view(Expense e) {
        String biz = e.getBusinessId() == null ? "Company (general)" : businesses.findById(e.getBusinessId()).map(b -> b.getBusinessName()).orElse("—");
        String by = users.findById(e.getCreatedBy()).map(u -> u.getFullName()).orElse("—");
        String decidedBy = decisions.findByExpenseId(e.getId()).map(d -> d.getApproverUserId() == null ? "Shareholder vote"
                : users.findById(d.getApproverUserId()).map(u -> u.getFullName()).orElse("—")).orElse(null);
        return new ExpenseView(e.getId(), e.getExpenseNumber(), e.getBusinessId(), biz, e.getExpenseCategory(), e.getDescription(),
                e.getVendorName(), e.getAmount(), e.getApprovedAmount(), e.getApprovalMode(), e.getApprovalId(), e.getStatus(),
                e.getRejectionReason(), e.getExpenseDate(), by, e.getCreatedBy(), e.getQuotationDocumentId(), e.getReceiptDocumentId(),
                e.getTransactionId(), e.getAssetId(), e.getCreatedAt(), decidedBy);
    }

    @Transactional
    public Expense request(ExpenseRequest r) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Only administrators or accountants can raise expense requests");
        if (!CATEGORIES.contains(r.expenseCategory())) throw ApiException.badRequest("Invalid expense category");
        if (r.businessId() != null) businesses.findById(r.businessId()).orElseThrow(() -> ApiException.notFound("Business"));
        BigDecimal amount = Money.round(r.amount());
        ApprovalType type = "ASSET_PURCHASE".equals(r.expenseCategory()) ? ApprovalType.ASSET_PURCHASE : ApprovalType.EXPENSE;
        Expense e = new Expense();
        e.setExpenseNumber(numbers.next("EXP"));
        e.setBusinessId(r.businessId());
        e.setExpenseCategory(r.expenseCategory());
        e.setDescription(r.description());
        e.setVendorName(r.vendorName());
        e.setAmount(amount);
        e.setQuotationDocumentId(r.quotationDocumentId());
        e.setCreatedBy(me.id());
        e.setExpenseDate(r.expenseDate() == null ? LocalDate.now(props.zone()) : r.expenseDate());
        e.setStatus("PENDING_APPROVAL");
        boolean delegated = approvals.withinDelegatedLimit(type, amount);
        e.setApprovalMode(delegated ? "DELEGATED" : "SHAREHOLDER_VOTE");
        expenses.save(e);
        if (delegated) {
            notifications.notifyRoles(List.of(RoleName.ADMIN, RoleName.ACCOUNTANT, RoleName.SUPER_ADMIN), NotificationType.EXPENSE_REQUESTED,
                    "Expense awaiting approval: " + e.getExpenseNumber(), "₹" + amount + " — " + r.description(), "/admin/expenses");
        } else {
            if (type == ApprovalType.ASSET_PURCHASE && r.quotationDocumentId() == null) {
                throw ApiException.rule("Attach a supporting quotation for asset purchases that need shareholder approval");
            }
            Approval a = approvals.open(type, e.getId(), (type == ApprovalType.ASSET_PURCHASE ? "Asset purchase: " : "Expense: ") + r.description(),
                    "Requested by " + me.fullName() + " for " + view(e).businessName() + ". Amount ₹" + amount
                            + (r.vendorName() == null ? "" : " to " + r.vendorName()) + ".", amount);
            e.setApprovalId(a.getId());
        }
        audit.log("EXPENSE_REQUESTED", "Expense", e.getId(), Map.of("number", e.getExpenseNumber(), "amount", amount, "mode", e.getApprovalMode()));
        return e;
    }

    @Transactional
    public Expense decideDelegated(UUID id, DecisionRequest r) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Not permitted");
        Expense e = expenses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Expense"));
        if (!"DELEGATED".equals(e.getApprovalMode())) throw ApiException.rule("This expense requires a shareholder vote; it cannot be approved directly");
        if (!"PENDING_APPROVAL".equals(e.getStatus())) throw ApiException.rule("Expense is already " + e.getStatus());
        if (e.getCreatedBy().equals(me.id())) throw ApiException.rule("You cannot approve your own expense request");
        BigDecimal approved = r.approve() ? (r.approvedAmount() == null ? e.getAmount() : Money.round(r.approvedAmount())) : null;
        if (approved != null && approved.compareTo(e.getAmount()) > 0) throw ApiException.rule("Approved amount cannot exceed requested amount");
        if (!r.approve() && (r.reason() == null || r.reason().isBlank())) throw ApiException.badRequest("Please give a reason for rejection");
        ExpenseApproval d = new ExpenseApproval();
        d.setExpenseId(id);
        d.setApproverUserId(me.id());
        d.setDecision(r.approve() ? "APPROVED" : "REJECTED");
        d.setApprovedAmount(approved);
        d.setReason(r.reason());
        decisions.save(d);
        e.setStatus(r.approve() ? "APPROVED" : "REJECTED");
        e.setApprovedAmount(approved);
        e.setRejectionReason(r.approve() ? null : r.reason());
        audit.log("EXPENSE_" + d.getDecision(), "Expense", id, Map.of("approvedAmount", String.valueOf(approved), "reason", String.valueOf(r.reason())));
        notifications.notify(e.getCreatedBy(), NotificationType.EXPENSE_DECIDED, "Expense " + d.getDecision().toLowerCase() + ": " + e.getExpenseNumber(),
                r.approve() ? "Approved ₹" + approved : "Reason: " + r.reason(), "/admin/expenses");
        return e;
    }

    @EventListener
    public void onDecision(ApprovalDecidedEvent ev) {
        if (ev.type() != ApprovalType.EXPENSE && ev.type() != ApprovalType.ASSET_PURCHASE) return;
        expenses.findForUpdate(ev.referenceId()).filter(e -> "PENDING_APPROVAL".equals(e.getStatus())).ifPresent(e -> {
            ExpenseApproval d = new ExpenseApproval();
            d.setExpenseId(e.getId());
            d.setApprovalId(ev.approvalId());
            d.setDecision(ev.approved() ? "APPROVED" : "REJECTED");
            d.setApprovedAmount(ev.approved() ? e.getAmount() : null);
            d.setReason("Shareholder vote outcome: " + ev.outcome());
            decisions.save(d);
            if (ev.approved()) {
                e.setStatus("APPROVED");
                e.setApprovedAmount(e.getAmount());
            } else {
                e.setStatus("CANCELLED".equals(ev.outcome()) ? "CANCELLED" : "REJECTED");
                e.setRejectionReason("Shareholder vote: " + ev.outcome());
            }
            expenses.save(e);
            notifications.notify(e.getCreatedBy(), NotificationType.EXPENSE_DECIDED, "Expense " + e.getStatus().toLowerCase() + ": " + e.getExpenseNumber(),
                    "Shareholder vote outcome: " + ev.outcome(), "/admin/expenses");
        });
    }

    /** Records the actual payment. Pessimistic lock + unique transaction link make double payment impossible. */
    @Transactional
    public Expense pay(UUID id, PayRequest r) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Not permitted");
        Expense e = expenses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Expense"));
        if ("PAID".equals(e.getStatus())) throw ApiException.conflict("This expense has already been paid");
        if (!"APPROVED".equals(e.getStatus())) throw ApiException.rule("Only approved expenses can be paid");
        if (!Set.of("CASH", "UPI", "BANK_TRANSFER", "CHEQUE").contains(r.paymentMethod())) throw ApiException.badRequest("Invalid payment method");
        BigDecimal amount = e.getApprovedAmount();
        var money = ledger.moneyAccountFor(r.paymentMethod());
        String debit = Accounts.forExpenseCategory(e.getExpenseCategory());
        String txType = switch (e.getExpenseCategory()) {
            case "ASSET_PURCHASE" -> "ASSET_PURCHASE";
            case "MAINTENANCE" -> "MAINTENANCE";
            default -> "EXPENSE";
        };
        String desc = e.getExpenseNumber() + ": " + e.getDescription();
        var posted = ledger.post(new LedgerService.TxSpec(txType, "OUT", amount, r.paymentMethod(), money.financialAccountId(), e.getBusinessId(),
                        r.reference(), e.getExpenseCategory(), desc, e.getApprovalId(), r.receiptDocumentId(), Instant.now()),
                desc, LocalDate.now(props.zone()), "Expense", e.getId(),
                List.of(Line.dr(debit, amount, e.getBusinessId(), desc), Line.cr(money.ledgerCode(), amount, e.getBusinessId(), desc)));
        e.setTransactionId(posted.transactionId());
        e.setReceiptDocumentId(r.receiptDocumentId());
        e.setStatus("PAID");
        audit.log("EXPENSE_PAID", "Expense", id, Map.of("transaction", posted.transactionNumber(), "amount", amount, "method", r.paymentMethod()));
        return e;
    }

    @Transactional
    public Expense cancel(UUID id) {
        AuthUser me = CurrentUser.get();
        Expense e = expenses.findForUpdate(id).orElseThrow(() -> ApiException.notFound("Expense"));
        if (!e.getCreatedBy().equals(me.id()) && !me.has(RoleName.SUPER_ADMIN)) throw ApiException.forbidden("Only the requester can cancel");
        if ("PENDING_APPROVAL".equals(e.getStatus()) && e.getApprovalId() != null) {
            approvals.cancel(e.getApprovalId(), "Expense request cancelled");
            return expenses.findById(id).orElseThrow();
        }
        if (!Set.of("PENDING_APPROVAL", "APPROVED").contains(e.getStatus())) throw ApiException.rule("Expense cannot be cancelled in status " + e.getStatus());
        e.setStatus("CANCELLED");
        audit.log("EXPENSE_CANCELLED", "Expense", id, null);
        return e;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExpenseView> search(String status, UUID businessId, String category, int page, int size) {
        var p = Pages.of(page, size, null, Set.of("createdAt", "amount", "expenseDate"), "createdAt");
        return PageResponse.of(expenses.search(status, businessId, category, p), this::view);
    }

    public Expense get(UUID id) {
        return expenses.findById(id).orElseThrow(() -> ApiException.notFound("Expense"));
    }
}
