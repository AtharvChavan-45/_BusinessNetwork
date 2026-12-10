package com.fbn.finance;

import com.fbn.audit.AuditService;
import com.fbn.business.BusinessRepositories.BusinessRepository;
import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.config.FbnProperties;
import com.fbn.finance.FinanceRepositories.*;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Financial transparency endpoints. Shareholders, accountants and administrators can VIEW all company
 * financial data; nobody can edit or delete a posted record (only correction workflows exist).
 */
@RestController
@RequestMapping("/api/finance")
@PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
public class FinanceController {
    private final TransactionRepository transactions;
    private final JournalEntryRepository entries;
    private final JournalLineRepository lines;
    private final ChartAccountRepository accounts;
    private final FinancialAccountRepository moneyAccounts;
    private final FinancialReportService reports;
    private final CorrectionService corrections;
    private final CorrectionService.CorrectionRepository correctionRepo;
    private final ReconciliationService reconciliation;
    private final ReconciliationService.ReconciliationRepository reconciliationRepo;
    private final ExpenseService expenses;
    private final BusinessRepository businesses;
    private final UserRepository users;
    private final AuditService audit;
    private final FbnProperties props;

    public FinanceController(TransactionRepository transactions, JournalEntryRepository entries, JournalLineRepository lines,
                             ChartAccountRepository accounts, FinancialAccountRepository moneyAccounts, FinancialReportService reports,
                             CorrectionService corrections, CorrectionService.CorrectionRepository correctionRepo,
                             ReconciliationService reconciliation, ReconciliationService.ReconciliationRepository reconciliationRepo,
                             ExpenseService expenses, BusinessRepository businesses, UserRepository users, AuditService audit, FbnProperties props) {
        this.transactions = transactions;
        this.entries = entries;
        this.lines = lines;
        this.accounts = accounts;
        this.moneyAccounts = moneyAccounts;
        this.reports = reports;
        this.corrections = corrections;
        this.correctionRepo = correctionRepo;
        this.reconciliation = reconciliation;
        this.reconciliationRepo = reconciliationRepo;
        this.expenses = expenses;
        this.businesses = businesses;
        this.users = users;
        this.audit = audit;
        this.props = props;
    }

    public record TransactionView(UUID id, String transactionNumber, String transactionType, String direction, BigDecimal amount,
                                  Instant transactionDate, UUID businessId, String businessName, String accountName, String paymentMethod,
                                  String referenceNumber, String category, String description, String createdBy, String verifiedBy,
                                  Instant verifiedAt, UUID approvalId, UUID receiptDocumentId, UUID reversalOfId, boolean reversed,
                                  String journalEntryNumber, UUID journalEntryId, String sourceType, UUID sourceId) {}

    private TransactionView view(FinancialTransaction t) {
        String biz = t.getBusinessId() == null ? null : businesses.findById(t.getBusinessId()).map(b -> b.getBusinessName()).orElse(null);
        String acct = t.getAccountId() == null ? null : moneyAccounts.findById(t.getAccountId()).map(FinancialAccount::getAccountName).orElse(null);
        var je = entries.findByTransactionId(t.getId()).stream().findFirst();
        return new TransactionView(t.getId(), t.getTransactionNumber(), t.getTransactionType(), t.getDirection(), t.getAmount(),
                t.getTransactionDate(), t.getBusinessId(), biz, acct, t.getPaymentMethod(), t.getReferenceNumber(), t.getCategory(),
                t.getDescription(), users.findById(t.getCreatedBy()).map(u -> u.getFullName()).orElse("System"),
                t.getVerifiedBy() == null ? null : users.findById(t.getVerifiedBy()).map(u -> u.getFullName()).orElse(null),
                t.getVerifiedAt(), t.getApprovalId(), t.getReceiptDocumentId(), t.getReversalOfId(),
                transactions.findByReversalOfId(t.getId()).isPresent(), je.map(JournalEntry::getEntryNumber).orElse(null),
                je.map(JournalEntry::getId).orElse(null), t.getSourceType(), t.getSourceId());
    }

    /**
     * Filters: period (daily/weekly/monthly via from/to), business, type (income/expense…), payment method,
     * direction, approval status (approved = linked to a shareholder approval).
     */
    @GetMapping("/transactions")
    public PageResponse<TransactionView> transactions(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                      @RequestParam(required = false) UUID businessId,
                                                      @RequestParam(required = false) String type,
                                                      @RequestParam(required = false) String direction,
                                                      @RequestParam(required = false) String paymentMethod,
                                                      @RequestParam(required = false) String category,
                                                      @RequestParam(required = false) String approval,
                                                      @RequestParam(required = false) String q,
                                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
                                                      @RequestParam(required = false) String sort) {
        Specification<FinancialTransaction> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (from != null) p.add(cb.greaterThanOrEqualTo(root.get("transactionDate"), from.atStartOfDay(props.zone()).toInstant()));
            if (to != null) p.add(cb.lessThan(root.get("transactionDate"), to.plusDays(1).atStartOfDay(props.zone()).toInstant()));
            if (businessId != null) p.add(cb.equal(root.get("businessId"), businessId));
            if (type != null && !type.isBlank()) p.add(root.get("transactionType").in(Arrays.asList(type.split(","))));
            if (direction != null && !direction.isBlank()) p.add(cb.equal(root.get("direction"), direction));
            if (paymentMethod != null && !paymentMethod.isBlank()) p.add(cb.equal(root.get("paymentMethod"), paymentMethod));
            if (category != null && !category.isBlank()) p.add(cb.equal(root.get("category"), category));
            if ("APPROVED".equalsIgnoreCase(approval)) p.add(cb.isNotNull(root.get("approvalId")));
            if ("NONE".equalsIgnoreCase(approval)) p.add(cb.isNull(root.get("approvalId")));
            if ("VERIFIED".equalsIgnoreCase(approval)) p.add(cb.isNotNull(root.get("verifiedBy")));
            if ("UNVERIFIED".equalsIgnoreCase(approval)) p.add(cb.isNull(root.get("verifiedBy")));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.toLowerCase() + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("description")), like), cb.like(cb.lower(root.get("transactionNumber")), like),
                        cb.like(cb.lower(cb.coalesce(root.get("referenceNumber"), "")), like)));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        var pageable = Pages.of(page, size, sort, Set.of("transactionDate", "amount", "createdAt"), "transactionDate");
        return PageResponse.of(transactions.findAll(spec, pageable), this::view);
    }

    @GetMapping("/transactions/{id}")
    public TransactionView transaction(@PathVariable UUID id) {
        return view(transactions.findById(id).orElseThrow(() -> ApiException.notFound("Transaction")));
    }

    /** Second-person verification stamp (maker–checker). The DB forbids the creator verifying their own transaction. */
    @PostMapping("/transactions/{id}/verify")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    @Transactional
    public TransactionView verify(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        FinancialTransaction t = transactions.findById(id).orElseThrow(() -> ApiException.notFound("Transaction"));
        if (t.getVerifiedBy() != null) throw ApiException.conflict("Already verified");
        if (t.getCreatedBy().equals(me.id())) throw ApiException.rule("A transaction must be verified by someone other than its creator");
        t.setVerifiedBy(me.id());
        t.setVerifiedAt(Instant.now());
        transactions.saveAndFlush(t);
        audit.log("TRANSACTION_VERIFIED", "Transaction", id, Map.of("number", t.getTransactionNumber()));
        return view(t);
    }

    public record JournalLineView(String accountCode, String accountName, String businessName, String entryType, BigDecimal debit, BigDecimal credit, String description) {}
    public record JournalView(UUID id, String entryNumber, LocalDate entryDate, String description, BigDecimal totalDebit, BigDecimal totalCredit,
                              String sourceType, UUID sourceId, UUID transactionId, UUID reversalOfEntryId, boolean reversed, String createdBy,
                              Instant createdAt, List<JournalLineView> lines) {}

    private JournalView journalView(JournalEntry j, boolean withLines) {
        Map<UUID, ChartAccount> acc = new HashMap<>();
        List<JournalLineView> lv = !withLines ? List.of() : lines.findByJournalEntryId(j.getId()).stream().map(l -> {
            ChartAccount a = acc.computeIfAbsent(l.getAccountId(), k -> accounts.findById(k).orElseThrow());
            String biz = l.getBusinessId() == null ? null : businesses.findById(l.getBusinessId()).map(b -> b.getBusinessName()).orElse(null);
            return new JournalLineView(a.getAccountCode(), a.getAccountName(), biz, l.getEntryType(), l.getDebitAmount(), l.getCreditAmount(), l.getDescription());
        }).toList();
        return new JournalView(j.getId(), j.getEntryNumber(), j.getEntryDate(), j.getDescription(), j.getTotalDebit(), j.getTotalCredit(),
                j.getSourceType(), j.getSourceId(), j.getTransactionId(), j.getReversalOfEntryId(), entries.findByReversalOfEntryId(j.getId()).isPresent(),
                users.findById(j.getCreatedBy()).map(u -> u.getFullName()).orElse("System"), j.getCreatedAt(), lv);
    }

    @GetMapping("/journal-entries")
    public PageResponse<JournalView> journals(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        var p = Pages.of(page, size, null, Set.of("entryDate", "createdAt"), "createdAt");
        return PageResponse.of(entries.search(from, to, q == null || q.isBlank() ? null : q, p), j -> journalView(j, true));
    }

    @GetMapping("/journal-entries/{id}")
    public JournalView journal(@PathVariable UUID id) {
        return journalView(entries.findById(id).orElseThrow(() -> ApiException.notFound("Journal entry")), true);
    }

    @GetMapping("/chart-of-accounts")
    public List<FinancialReportService.AccountBalance> chart(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return reports.balances(null, asOf == null ? LocalDate.now(props.zone()) : asOf, null);
    }

    @GetMapping("/accounts")
    public List<Map<String, Object>> moneyAccounts() {
        LocalDate today = LocalDate.now(props.zone());
        var bal = reports.balances(null, today, null);
        List<Map<String, Object>> out = new ArrayList<>();
        for (FinancialAccount fa : moneyAccounts.findAll()) {
            ChartAccount ca = accounts.findById(fa.getLedgerAccountId()).orElseThrow();
            BigDecimal b = bal.stream().filter(x -> x.code().equals(ca.getAccountCode())).map(FinancialReportService.AccountBalance::balance).findFirst().orElse(BigDecimal.ZERO);
            out.add(Map.of("id", fa.getId(), "accountName", fa.getAccountName(), "accountType", fa.getAccountType(),
                    "ledgerCode", ca.getAccountCode(), "last4", Objects.toString(fa.getAccountNumberLast4(), ""), "balance", b, "status", fa.getStatus()));
        }
        return out;
    }

    @GetMapping("/reports/trial-balance")
    public Map<String, Object> trialBalance(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return reports.trialBalance(asOf == null ? LocalDate.now(props.zone()) : asOf);
    }

    @GetMapping("/reports/income-statement")
    public Map<String, Object> incomeStatement(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                               @RequestParam(required = false) UUID businessId) {
        return reports.incomeStatement(from, to, businessId);
    }

    @GetMapping("/reports/balance-sheet")
    public Map<String, Object> balanceSheet(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return reports.balanceSheet(asOf == null ? LocalDate.now(props.zone()) : asOf);
    }

    @GetMapping("/reports/cash-flow")
    public Map<String, Object> cashFlow(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.cashFlow(from, to);
    }

    @GetMapping("/reports/general-ledger")
    public List<Map<String, Object>> generalLedger(@RequestParam String accountCode,
                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.generalLedger(accountCode, from, to);
    }

    // -------- corrections
    @GetMapping("/corrections")
    public List<CorrectionService.CorrectionRequest> corrections() { return correctionRepo.findAllByOrderByCreatedAtDesc(); }

    @PostMapping("/corrections")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public CorrectionService.CorrectionRequest requestCorrection(@Valid @RequestBody CorrectionService.CorrectionBody r) { return corrections.request(r); }

    // -------- reconciliation
    @GetMapping("/reconciliations")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public List<ReconciliationService.Reconciliation> reconciliations() { return reconciliationRepo.findAllByOrderByReconciliationDateDesc(); }

    @PostMapping("/reconciliations")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    public ReconciliationService.Reconciliation reconcile(@Valid @RequestBody ReconciliationService.ReconcileRequest r) { return reconciliation.reconcile(r); }

    // -------- expenses
    @GetMapping("/expenses")
    public PageResponse<ExpenseService.ExpenseView> expenses(@RequestParam(required = false) String status, @RequestParam(required = false) UUID businessId,
                                                             @RequestParam(required = false) String category,
                                                             @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return expenses.search(status, businessId, category, page, size);
    }

    @GetMapping("/expenses/{id}")
    public ExpenseService.ExpenseView expense(@PathVariable UUID id) { return expenses.view(expenses.get(id)); }

    @PostMapping("/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public ExpenseService.ExpenseView requestExpense(@Valid @RequestBody ExpenseService.ExpenseRequest r) { return expenses.view(expenses.request(r)); }

    @PostMapping("/expenses/{id}/decide")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public ExpenseService.ExpenseView decide(@PathVariable UUID id, @Valid @RequestBody ExpenseService.DecisionRequest r) { return expenses.view(expenses.decideDelegated(id, r)); }

    @PostMapping("/expenses/{id}/pay")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public ExpenseService.ExpenseView pay(@PathVariable UUID id, @Valid @RequestBody ExpenseService.PayRequest r) { return expenses.view(expenses.pay(id, r)); }

    @PostMapping("/expenses/{id}/cancel")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public ExpenseService.ExpenseView cancel(@PathVariable UUID id) { return expenses.view(expenses.cancel(id)); }
}
