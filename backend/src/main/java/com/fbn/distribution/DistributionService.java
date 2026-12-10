package com.fbn.distribution;

import com.fbn.approval.ApprovalDecidedEvent;
import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.closing.ClosingEntities.FinancialPeriod;
import com.fbn.closing.ClosingEntities.PeriodRepository;
import com.fbn.closing.ClosingService;
import com.fbn.closing.SettingsService;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.config.FbnProperties;
import com.fbn.distribution.DistributionEntities.*;
import com.fbn.document.Document;
import com.fbn.document.DocumentService;
import com.fbn.finance.Accounts;
import com.fbn.finance.LedgerService;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.shareholder.OwnershipService;
import com.fbn.shareholder.ShareEntities.Shareholder;
import com.fbn.shareholder.ShareEntities.Shareholding;
import com.fbn.shareholder.ShareRepositories.ShareholderRepository;
import com.fbn.user.RoleName;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Profit distribution (dividend) workflow. Nothing is ever distributed automatically:
 *  1. PROPOSED            — an accountant/admin proposes an amount ≤ the period's distributable profit; holders and
 *                           amounts are fixed from the share register on the record date (dividend-bearing shares).
 *  2. ACCOUNTING_VERIFIED — a DIFFERENT accountant verifies the figures (DB check: verifier ≠ proposer).
 *  3. PENDING_APPROVAL    — legal check confirmed and a Board resolution attached; a weighted shareholder vote opens.
 *  4. DECLARED            — on approval the dividend is declared: Dr Retained earnings / Cr Dividend payable (+ TDS payable).
 *  5. PAID                — each shareholder is paid individually through the ledger; batch is PAID when all rows are.
 */
@Service
public class DistributionService {
    private final BatchRepository batches;
    private final ProfitDistributionRepository rows;
    private final PeriodRepository periods;
    private final ClosingService closing;
    private final OwnershipService ownership;
    private final ShareholderRepository shareholders;
    private final ApprovalService approvals;
    private final DocumentService documents;
    private final LedgerService ledger;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final BlockchainOutboxService outbox;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final FbnProperties props;

    public DistributionService(BatchRepository batches, ProfitDistributionRepository rows, PeriodRepository periods, ClosingService closing,
                               OwnershipService ownership, ShareholderRepository shareholders, ApprovalService approvals, DocumentService documents,
                               LedgerService ledger, SettingsService settings, NotificationService notifications, BlockchainOutboxService outbox,
                               AuditService audit, JdbcTemplate jdbc, FbnProperties props) {
        this.batches = batches;
        this.rows = rows;
        this.periods = periods;
        this.closing = closing;
        this.ownership = ownership;
        this.shareholders = shareholders;
        this.approvals = approvals;
        this.documents = documents;
        this.ledger = ledger;
        this.settings = settings;
        this.notifications = notifications;
        this.outbox = outbox;
        this.audit = audit;
        this.jdbc = jdbc;
        this.props = props;
    }

    public record ProposeRequest(UUID financialPeriodId, BigDecimal amount, LocalDate recordDate) {}
    public record LegalRequest(boolean legalCheckConfirmed, String notes, UUID boardResolutionDocumentId) {}
    public record PayRequest(String paymentMethod, String reference) {}
    public record BatchView(DistributionBatch batch, String periodName, List<Map<String, Object>> rows) {}

    @Transactional
    public DistributionBatch propose(ProposeRequest r) {
        AuthUser me = CurrentUser.get();
        if (r == null || r.financialPeriodId() == null || r.amount() == null || r.recordDate() == null)
            throw ApiException.badRequest("financialPeriodId, amount and recordDate are required");
        BigDecimal amount = Money.round(r.amount());
        if (amount.signum() <= 0) throw ApiException.badRequest("Amount must be positive");
        FinancialPeriod p = periods.findById(r.financialPeriodId()).orElseThrow(() -> ApiException.notFound("Financial period"));
        if (!"CLOSED".equals(p.getStatus())) throw ApiException.rule("Only a closed financial period can be the basis of a distribution");
        if (r.recordDate().isBefore(p.getEndDate())) throw ApiException.rule("The record date must be on or after the end of the period");
        if (r.recordDate().isAfter(LocalDate.now(props.zone()))) throw ApiException.rule("The record date cannot be in the future");
        BigDecimal available = Money.round(closing.accumulatedProfits(LocalDate.now(props.zone())).subtract(undeclaredCommitments()));
        BigDecimal cap = p.getDistributableProfit().min(available.max(Money.ZERO));
        if (amount.compareTo(cap) > 0)
            throw ApiException.rule("Proposed amount ₹" + amount + " exceeds the legally distributable profit ₹" + cap
                    + " (period distributable ₹" + p.getDistributableProfit() + ", accumulated profits available ₹" + available + ")");

        List<Shareholding> holdings = ownership.dividendHoldingsOn(r.recordDate());
        long total = holdings.stream().mapToLong(Shareholding::getNumberOfShares).sum();
        if (total == 0) throw ApiException.rule("No dividend-bearing shares were held on the record date");

        DistributionBatch b = new DistributionBatch();
        b.setFinancialPeriodId(p.getId());
        b.setRecordDate(r.recordDate());
        b.setTotalDistributable(p.getDistributableProfit());
        b.setTotalProposed(amount);
        BigDecimal tdsRate = settings.decimal("distribution.tds_rate_percent", "10");
        BigDecimal threshold = settings.decimal("distribution.tds_threshold", "5000");
        b.setTdsRate(tdsRate);
        b.setProposedBy(me.id());
        try {
            batches.saveAndFlush(b);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw ApiException.conflict("An active distribution already exists for this period");
        }
        List<BigDecimal> split = Money.allocate(amount, holdings.stream().map(Shareholding::getNumberOfShares).toList());
        for (int i = 0; i < holdings.size(); i++) {
            Shareholding h = holdings.get(i);
            ProfitDistribution d = new ProfitDistribution();
            d.setBatchId(b.getId());
            d.setFinancialPeriodId(p.getId());
            d.setShareholderId(h.getShareholderId());
            d.setShareClassId(h.getShareClassId());
            d.setSharesHeld(h.getNumberOfShares());
            d.setSharePercentage(OwnershipService.pct(h.getNumberOfShares(), total));
            BigDecimal gross = split.get(i);
            d.setProposedAmount(gross);
            d.setTdsAmount(tdsFor(h.getShareholderId(), gross, tdsRate, threshold, r.recordDate()));
            d.setNetAmount(gross.subtract(d.getTdsAmount()));
            rows.save(d);
        }
        audit.log("DISTRIBUTION_PROPOSED", "DistributionBatch", b.getId(), Map.of("period", p.getPeriodName(), "amount", amount, "recordDate", r.recordDate()));
        notifications.notifyRoles(List.of(RoleName.ACCOUNTANT), NotificationType.DISTRIBUTION_UPDATE, "Distribution needs verification",
                "₹" + amount + " for " + p.getPeriodName() + " proposed by " + me.fullName(), "/accountant/distributions/" + b.getId());
        return b;
    }

    /** TDS applies when this shareholder's dividends in the Indian financial year (Apr–Mar) exceed the threshold. */
    private BigDecimal tdsFor(UUID shareholderId, BigDecimal gross, BigDecimal rate, BigDecimal threshold, LocalDate onDate) {
        Shareholder sh = shareholders.findById(shareholderId).orElseThrow();
        if (!"INDIVIDUAL".equals(sh.getShareholderType()) && sh.getShareholderType() != null) return Money.ZERO;
        LocalDate fyStart = onDate.getMonthValue() >= 4 ? LocalDate.of(onDate.getYear(), 4, 1) : LocalDate.of(onDate.getYear() - 1, 4, 1);
        BigDecimal earlier = jdbc.queryForObject("""
                SELECT COALESCE(SUM(d.approved_amount), 0) FROM profit_distributions d JOIN distribution_batches b ON b.id = d.batch_id
                WHERE d.shareholder_id = ? AND b.status IN ('DECLARED','PAID') AND b.record_date >= ?
                """, BigDecimal.class, shareholderId, fyStart);
        return earlier.add(gross).compareTo(threshold) > 0 ? Money.percentOf(gross, rate) : Money.ZERO;
    }

    private BigDecimal undeclaredCommitments() {
        return batches.findByStatusIn(List.of("PROPOSED", "ACCOUNTING_VERIFIED", "PENDING_APPROVAL", "APPROVED")).stream()
                .map(DistributionBatch::getTotalProposed).reduce(Money.ZERO, BigDecimal::add);
    }

    @Transactional
    public DistributionBatch verifyAccounting(UUID id) {
        AuthUser me = CurrentUser.get();
        DistributionBatch b = load(id);
        if (!"PROPOSED".equals(b.getStatus())) throw ApiException.rule("Only a proposed distribution can be verified");
        if (b.getProposedBy().equals(me.id())) throw ApiException.rule("The proposer cannot verify their own distribution (maker-checker)");
        BigDecimal sum = rows.findByBatchId(id).stream().map(ProfitDistribution::getProposedAmount).reduce(Money.ZERO, BigDecimal::add);
        if (sum.compareTo(b.getTotalProposed()) != 0) throw ApiException.rule("Per-shareholder amounts do not add up to the batch total");
        b.setAccountingVerifiedBy(me.id());
        b.setAccountingVerifiedAt(Instant.now());
        b.setStatus("ACCOUNTING_VERIFIED");
        audit.log("DISTRIBUTION_ACCOUNTING_VERIFIED", "DistributionBatch", id, Map.of());
        return b;
    }

    /** Legal check + Board resolution, then a weighted shareholder vote (PROFIT_DISTRIBUTION policy, default 80%). */
    @Transactional
    public DistributionBatch legalAndSubmit(UUID id, LegalRequest r) {
        DistributionBatch b = load(id);
        if (!"ACCOUNTING_VERIFIED".equals(b.getStatus())) throw ApiException.rule("Accounting verification must be completed first");
        if (r == null || !r.legalCheckConfirmed()) throw ApiException.rule("Legal and compliance check must be confirmed");
        if (r.boardResolutionDocumentId() == null) throw ApiException.rule("A Board resolution document is required");
        Document doc = documents.get(r.boardResolutionDocumentId());
        if (!"BOARD_RESOLUTION".equals(doc.getDocumentType())) throw ApiException.rule("The attached document must be a Board resolution");
        b.setLegalCheckConfirmed(true);
        b.setLegalCheckNotes(r.notes());
        b.setBoardResolutionDocumentId(doc.getId());
        FinancialPeriod p = periods.findById(b.getFinancialPeriodId()).orElseThrow();
        var a = approvals.open(ApprovalType.PROFIT_DISTRIBUTION, b.getId(), "Profit distribution for " + p.getPeriodName(),
                "Distribute ₹" + b.getTotalProposed() + " to shareholders of record on " + b.getRecordDate()
                        + " (TDS " + b.getTdsRate() + "% where applicable). Distributable profit ₹" + b.getTotalDistributable() + ".",
                b.getTotalProposed());
        b.setApprovalId(a.getId());
        b.setStatus("PENDING_APPROVAL");
        rows.findByBatchId(id).forEach(d -> d.setApprovalId(a.getId()));
        audit.log("DISTRIBUTION_SUBMITTED_FOR_APPROVAL", "DistributionBatch", id, Map.of("approvalId", a.getId()));
        return b;
    }

    @EventListener
    public void onDecision(ApprovalDecidedEvent e) {
        if (e.type() != ApprovalType.PROFIT_DISTRIBUTION) return;
        batches.findById(e.referenceId()).filter(b -> "PENDING_APPROVAL".equals(b.getStatus())).ifPresent(b -> {
            List<ProfitDistribution> list = rows.findByBatchId(b.getId());
            if (!e.approved()) {
                b.setStatus("CANCELLED".equals(e.outcome()) ? "CANCELLED" : "REJECTED");
                list.forEach(d -> d.setPaymentStatus(b.getStatus()));
                audit.log("DISTRIBUTION_" + b.getStatus(), "DistributionBatch", b.getId(), Map.of("outcome", e.outcome()));
                return;
            }
            FinancialPeriod p = periods.findById(b.getFinancialPeriodId()).orElseThrow();
            BigDecimal tds = list.stream().map(ProfitDistribution::getTdsAmount).reduce(Money.ZERO, BigDecimal::add);
            BigDecimal net = b.getTotalProposed().subtract(tds);
            String desc = "Dividend declared for " + p.getPeriodName();
            List<Line> lines = new ArrayList<>();
            lines.add(Line.dr(Accounts.RETAINED_EARNINGS, b.getTotalProposed(), null, desc));
            lines.add(Line.cr(Accounts.DIVIDEND_PAYABLE, net, null, desc));
            if (tds.signum() > 0) lines.add(Line.cr(Accounts.TDS_PAYABLE, tds, null, desc + " (TDS)"));
            var posted = ledger.post(null, desc, LocalDate.now(props.zone()), "DistributionBatch", b.getId(), lines);
            b.setDeclarationEntryId(posted.journalEntryId());
            b.setStatus("DECLARED");
            for (ProfitDistribution d : list) {
                d.setApprovedAmount(d.getProposedAmount());
                d.setPaymentStatus(d.getProposedAmount().signum() == 0 ? "PAID" : "APPROVED");
            }
            outbox.record("PROFIT_DISTRIBUTION_DECLARED", "DistributionBatch", b.getId(), Map.of("period", p.getPeriodName(),
                    "total", b.getTotalProposed().toPlainString(), "recordDate", b.getRecordDate().toString(), "approvalId", e.approvalId().toString()));
            audit.log("DISTRIBUTION_DECLARED", "DistributionBatch", b.getId(), Map.of("total", b.getTotalProposed(), "journal", posted.entryNumber()));
            notifyHolders(list, "Dividend declared", "A dividend for " + p.getPeriodName() + " has been declared.");
        });
    }

    @Transactional
    public ProfitDistribution pay(UUID rowId, PayRequest r) {
        AuthUser me = CurrentUser.get();
        ProfitDistribution d = jdbcLockRow(rowId);
        DistributionBatch b = load(d.getBatchId());
        if (!"DECLARED".equals(b.getStatus())) throw ApiException.rule("The dividend has not been declared");
        if ("PAID".equals(d.getPaymentStatus())) throw ApiException.conflict("Already paid");
        if (!"APPROVED".equals(d.getPaymentStatus())) throw ApiException.rule("This entry is not payable");
        if (r == null || !Set.of("CASH", "UPI", "BANK_TRANSFER", "CHEQUE").contains(r.paymentMethod())) throw ApiException.badRequest("Invalid payment method");
        Shareholder sh = shareholders.findById(d.getShareholderId()).orElseThrow();
        if (me.id().equals(sh.getUserId())) throw ApiException.rule("You cannot record a dividend payment to yourself");
        var money = ledger.moneyAccountFor(r.paymentMethod());
        String desc = "Dividend payment " + sh.getShareholderCode();
        var posted = ledger.post(new LedgerService.TxSpec("DIVIDEND_PAYMENT", "OUT", d.getNetAmount(), r.paymentMethod(), money.financialAccountId(),
                        null, r.reference(), "DIVIDEND", desc, b.getApprovalId(), null, Instant.now()),
                desc, LocalDate.now(props.zone()), "ProfitDistribution", d.getId(),
                List.of(Line.dr(Accounts.DIVIDEND_PAYABLE, d.getNetAmount(), null, desc), Line.cr(money.ledgerCode(), d.getNetAmount(), null, desc)));
        d.setTransactionId(posted.transactionId());
        d.setTransactionReference(r.reference());
        d.setPaymentDate(Instant.now());
        d.setPaymentStatus("PAID");
        rows.flush();
        if (rows.findByBatchId(b.getId()).stream().allMatch(x -> "PAID".equals(x.getPaymentStatus()))) b.setStatus("PAID");
        audit.log("DIVIDEND_PAID", "ProfitDistribution", d.getId(), Map.of("net", d.getNetAmount(), "tds", d.getTdsAmount(), "transaction", posted.transactionNumber()));
        if (sh.getUserId() != null)
            notifications.notify(sh.getUserId(), NotificationType.DISTRIBUTION_UPDATE, "Dividend paid",
                    "₹" + d.getNetAmount() + " (TDS ₹" + d.getTdsAmount() + ") via " + r.paymentMethod(), "/shareholder/distributions");
        return d;
    }

    private ProfitDistribution jdbcLockRow(UUID id) {
        jdbc.queryForList("SELECT id FROM profit_distributions WHERE id = ? FOR UPDATE", id);
        return rows.findById(id).orElseThrow(() -> ApiException.notFound("Distribution entry"));
    }

    @Transactional
    public DistributionBatch cancel(UUID id, String reason) {
        DistributionBatch b = load(id);
        if (!Set.of("PROPOSED", "ACCOUNTING_VERIFIED", "PENDING_APPROVAL").contains(b.getStatus()))
            throw ApiException.rule("A declared dividend cannot be cancelled; it is a liability to shareholders");
        if ("PENDING_APPROVAL".equals(b.getStatus()) && b.getApprovalId() != null) {
            approvals.cancel(b.getApprovalId(), reason == null ? "Distribution cancelled" : reason);
            return load(id);
        }
        b.setStatus("CANCELLED");
        rows.findByBatchId(id).forEach(d -> d.setPaymentStatus("CANCELLED"));
        audit.log("DISTRIBUTION_CANCELLED", "DistributionBatch", id, Map.of("reason", String.valueOf(reason)));
        return b;
    }

    private void notifyHolders(List<ProfitDistribution> list, String title, String msg) {
        List<UUID> users = list.stream().map(d -> shareholders.findById(d.getShareholderId()).map(Shareholder::getUserId).orElse(null))
                .filter(Objects::nonNull).distinct().toList();
        notifications.notifyAll(users, NotificationType.DISTRIBUTION_UPDATE, title, msg, "/shareholder/distributions");
    }

    private DistributionBatch load(UUID id) { return batches.findById(id).orElseThrow(() -> ApiException.notFound("Distribution")); }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT b.id, b.status, b.record_date, b.total_distributable, b.total_proposed, b.tds_rate, b.approval_id, b.created_at,
                       p.period_name, u.full_name AS proposed_by_name
                FROM distribution_batches b JOIN financial_periods p ON p.id = b.financial_period_id JOIN users u ON u.id = b.proposed_by
                ORDER BY b.created_at DESC
                """);
    }

    @Transactional(readOnly = true)
    public BatchView view(UUID id) {
        DistributionBatch b = load(id);
        String period = periods.findById(b.getFinancialPeriodId()).map(FinancialPeriod::getPeriodName).orElse("");
        AuthUser me = CurrentUser.get();
        List<Map<String, Object>> list = jdbc.queryForList("""
                SELECT d.id, d.shareholder_id, s.shareholder_code, u.full_name, s.user_id, d.shares_held, d.share_percentage, d.proposed_amount,
                       d.approved_amount, d.tds_amount, d.net_amount, d.payment_status, d.payment_date, d.transaction_reference
                FROM profit_distributions d JOIN shareholders s ON s.id = d.shareholder_id LEFT JOIN users u ON u.id = s.user_id
                WHERE d.batch_id = ? ORDER BY s.shareholder_code
                """, id);
        return new BatchView(b, period, list);
    }

    /** A shareholder's own dividend history. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine() {
        UUID uid = CurrentUser.get().id();
        return jdbc.queryForList("""
                SELECT d.id, p.period_name, b.status AS batch_status, b.record_date, d.shares_held, d.share_percentage, d.proposed_amount,
                       d.tds_amount, d.net_amount, d.payment_status, d.payment_date
                FROM profit_distributions d JOIN distribution_batches b ON b.id = d.batch_id JOIN financial_periods p ON p.id = d.financial_period_id
                JOIN shareholders s ON s.id = d.shareholder_id WHERE s.user_id = ? ORDER BY d.created_at DESC
                """, uid);
    }
}
