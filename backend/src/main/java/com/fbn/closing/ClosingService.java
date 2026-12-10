package com.fbn.closing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fbn.asset.AssetService;
import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.catalog.CatalogEntities.Asset;
import com.fbn.catalog.CatalogRepositories.AssetRepository;
import com.fbn.closing.ClosingEntities.*;
import com.fbn.common.ApiException;
import com.fbn.common.Hashing;
import com.fbn.common.Money;
import com.fbn.config.FbnProperties;
import com.fbn.document.Document;
import com.fbn.document.DocumentService;
import com.fbn.finance.Accounts;
import com.fbn.finance.FinancialReportService;
import com.fbn.finance.LedgerService;
import com.fbn.finance.LedgerService.Line;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Monthly financial closing for the PREVIOUS month (scheduled 1st of each month, 18:00 Asia/Kolkata).
 *
 * Idempotent: the run key (YYYY-MM) is unique in the database and the job takes a transaction-scoped advisory lock,
 * so concurrent or repeated triggers can never close a month twice or post depreciation twice.
 *
 * It NEVER pays anyone. It computes the legally distributable profit (after depreciation, tax provision and
 * reserves, and never more than accumulated profits) and publishes a report. Any dividend must then go through the
 * distribution workflow (accounting verification → legal check & Board resolution → shareholder approval → payment).
 */
@Service
public class ClosingService {
    private static final Logger log = LoggerFactory.getLogger(ClosingService.class);
    private static final List<String> REVENUE = List.of(Accounts.SERVICE_REVENUE, Accounts.OTHER_INCOME, Accounts.REFUNDS);

    private final PeriodRepository periods;
    private final ClosingRecordRepository records;
    private final FinancialReportService reports;
    private final LedgerService ledger;
    private final AssetRepository assets;
    private final SettingsService settings;
    private final DocumentService documents;
    private final NotificationService notifications;
    private final BlockchainOutboxService outbox;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final FbnProperties props;

    public ClosingService(PeriodRepository periods, ClosingRecordRepository records, FinancialReportService reports, LedgerService ledger,
                          AssetRepository assets, SettingsService settings, DocumentService documents, NotificationService notifications,
                          BlockchainOutboxService outbox, AuditService audit, JdbcTemplate jdbc, ObjectMapper mapper, FbnProperties props) {
        this.periods = periods;
        this.records = records;
        this.reports = reports;
        this.ledger = ledger;
        this.assets = assets;
        this.settings = settings;
        this.documents = documents;
        this.notifications = notifications;
        this.outbox = outbox;
        this.audit = audit;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.props = props;
    }

    public record Result(FinancialPeriod period, ClosingRecord record, boolean alreadyClosed) {}

    @Transactional
    public Result close(YearMonth month, String trigger) {
        AuthUser actor = CurrentUser.get();
        YearMonth current = YearMonth.now(props.zone());
        if (!month.isBefore(current)) throw ApiException.rule("Only completed months can be closed (" + month + " is not over yet)");
        String runKey = month.toString();
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtext(?))", Boolean.class, "fbn_closing_" + runKey);
        if (!Boolean.TRUE.equals(locked)) throw ApiException.conflict("Closing for " + runKey + " is already running");

        Optional<ClosingRecord> existing = records.findByRunKey(runKey);
        if (existing.isPresent() && "COMPLETED".equals(existing.get().getStatus())) {
            return new Result(periods.findById(existing.get().getFinancialPeriodId()).orElseThrow(), existing.get(), true);
        }
        LocalDate start = month.atDay(1), end = month.atEndOfMonth();
        FinancialPeriod p = periods.findByCompanyIdAndStartDate(props.companyId(), start).orElseGet(() -> {
            FinancialPeriod n = new FinancialPeriod();
            n.setCompanyId(props.companyId());
            n.setPeriodName(runKey);
            n.setStartDate(start);
            n.setEndDate(end);
            return periods.saveAndFlush(n);
        });
        ClosingRecord rec = existing.orElseGet(ClosingRecord::new);
        rec.setFinancialPeriodId(p.getId());
        rec.setRunKey(runKey);
        rec.setStatus("RUNNING");
        rec.setTriggeredBy(trigger);
        rec.setTriggeredByUser(actor.id());
        rec.setStartedAt(Instant.now());
        rec.setErrorMessage(null);
        records.saveAndFlush(rec);

        // 1–4: revenue, expenses, salaries, maintenance (from the books, before closing entries)
        BigDecimal revenue = revenueFor(start, end);
        // 5: depreciation for the month (posted once; guarded by the unique run key)
        BigDecimal depreciation = BigDecimal.ZERO;
        if (rec.getDepreciationEntryId() == null) {
            Map<UUID, BigDecimal> byBusiness = new LinkedHashMap<>();
            for (Asset a : assets.findAll()) {
                if (a.getPurchaseDate() == null || a.getPurchaseDate().isAfter(end) || Set.of("SOLD", "RETIRED").contains(a.getStatus())) continue;
                BigDecimal before = AssetService.accumulatedDepreciation(a, start);
                BigDecimal after = AssetService.accumulatedDepreciation(a, end.plusDays(1));
                BigDecimal m = after.subtract(before);
                if (m.signum() > 0) byBusiness.merge(a.getBusinessId() == null ? new UUID(0, 0) : a.getBusinessId(), m, BigDecimal::add);
            }
            depreciation = byBusiness.values().stream().reduce(Money.ZERO, BigDecimal::add);
            if (depreciation.signum() > 0) {
                List<Line> lines = new ArrayList<>();
                byBusiness.forEach((biz, amt) -> {
                    UUID b = biz.equals(new UUID(0, 0)) ? null : biz;
                    lines.add(Line.dr(Accounts.DEPRECIATION, amt, b, "Depreciation " + runKey));
                    lines.add(Line.cr(Accounts.ACCUMULATED_DEPRECIATION, amt, b, "Depreciation " + runKey));
                });
                rec.setDepreciationEntryId(ledger.post(null, "Monthly depreciation " + runKey, end, "Closing", rec.getId(), lines).journalEntryId());
            }
        }
        var is = reports.incomeStatement(start, end, null);
        BigDecimal expensesBeforeTax = (BigDecimal) is.get("totalExpenses");
        BigDecimal salaries = reports.periodTotal(List.of(Accounts.SALARIES), start, end);
        BigDecimal maintenance = reports.periodTotal(List.of(Accounts.MAINTENANCE), start, end);
        BigDecimal profitBeforeTax = revenue.subtract(expensesBeforeTax);

        // 6: tax provision (estimate) — posted as an accrual so the books reflect the liability
        BigDecimal taxRate = settings.decimal("closing.tax_rate_percent", "25.17");
        BigDecimal tax = profitBeforeTax.signum() > 0 ? Money.percentOf(profitBeforeTax, taxRate) : Money.ZERO;
        if (tax.signum() > 0) {
            ledger.post(null, "Income tax provision " + runKey + " @" + taxRate + "%", end, "ClosingTax", rec.getId(),
                    List.of(Line.dr(Accounts.INCOME_TAX, tax, null, "Tax provision " + runKey), Line.cr(Accounts.TAX_PROVISION, tax, null, "Tax provision " + runKey)));
        }
        BigDecimal netProfit = profitBeforeTax.subtract(tax);
        // 7: reserves
        BigDecimal reservePct = settings.decimal("closing.reserve_percent", "10");
        BigDecimal reserve = netProfit.signum() > 0 ? Money.percentOf(netProfit, reservePct) : Money.ZERO;
        // 8–9: distributable = this month's profit after reserve, capped by accumulated undistributed profits (no distribution out of capital)
        BigDecimal accumulated = accumulatedProfits(end);
        BigDecimal distributable = netProfit.subtract(reserve).min(accumulated.subtract(reserve)).max(Money.ZERO);

        p.setTotalRevenue(revenue);
        p.setTotalExpenses(expensesBeforeTax.add(tax));
        p.setSalaryExpense(salaries);
        p.setMaintenanceExpense(maintenance);
        p.setDepreciation(depreciation);
        p.setTaxProvision(tax);
        p.setReserveAmount(reserve);
        p.setNetProfit(netProfit);
        p.setDistributableProfit(Money.round(distributable));
        p.setStatus("CLOSED");
        p.setClosedAt(Instant.now());

        // 10: report (JSON + PDF stored as a shareholder-visible document)
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("period", runKey);
        report.put("revenue", revenue);
        report.put("expensesBeforeTax", expensesBeforeTax);
        report.put("salaryExpense", salaries);
        report.put("maintenanceExpense", maintenance);
        report.put("depreciation", depreciation);
        report.put("profitBeforeTax", profitBeforeTax);
        report.put("taxRatePercent", taxRate);
        report.put("taxProvision", tax);
        report.put("netProfit", netProfit);
        report.put("reservePercent", reservePct);
        report.put("reserve", reserve);
        report.put("accumulatedProfits", accumulated);
        report.put("distributableProfit", p.getDistributableProfit());
        report.put("revenueByBusiness", reports.revenueByBusiness(start, end));
        report.put("note", "Distributable profit is an indicative figure. No distribution happens automatically; a dividend requires "
                + "accounting verification, legal checks, a Board resolution and shareholder approval.");
        try {
            rec.setReportJson(mapper.writeValueAsString(report));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        Document pdf = documents.storeAs(actor, pdf(report), "application/pdf", new DocumentService.UploadMeta("FINANCIAL_REPORT",
                "Monthly financial report " + runKey + ".pdf", "FinancialPeriod", p.getId(), "SHAREHOLDERS", end, null, null));
        rec.setReportDocumentId(pdf.getId());
        rec.setStatus("COMPLETED");
        rec.setCompletedAt(Instant.now());
        records.saveAndFlush(rec);
        outbox.record("MONTHLY_CLOSING", "FinancialPeriod", p.getId(), Map.of("period", runKey, "netProfit", netProfit.toPlainString(),
                "distributable", p.getDistributableProfit().toPlainString(), "reportSha256", Hashing.sha256(rec.getReportJson())));
        audit.log("MONTHLY_CLOSING_COMPLETED", "FinancialPeriod", p.getId(), Map.of("period", runKey, "netProfit", netProfit, "trigger", trigger));
        // 11: notify shareholders
        notifications.notifyRoles(List.of(RoleName.SHAREHOLDER, RoleName.ACCOUNTANT), NotificationType.MONTHLY_REPORT_AVAILABLE,
                "Monthly report available: " + runKey, "Revenue ₹" + revenue + ", net profit ₹" + netProfit + ".", "/shareholder/reports");
        log.info("Monthly closing {} completed: revenue {} net {}", runKey, revenue, netProfit);
        return new Result(p, rec, false);
    }

    private BigDecimal revenueFor(LocalDate from, LocalDate to) {
        return (BigDecimal) reports.incomeStatement(from, to, null).get("totalRevenue");
    }

    /** All-time profit up to a date, minus dividends already declared (debited to retained earnings) and transfers to reserves. */
    public BigDecimal accumulatedProfits(LocalDate asOf) {
        var is = reports.incomeStatement(LocalDate.of(2000, 1, 1), asOf, null);
        BigDecimal pnl = ((BigDecimal) is.get("netProfit"));
        BigDecimal retained = reports.accountBalance(Accounts.RETAINED_EARNINGS, asOf);
        return Money.round(pnl.add(retained));
    }

    private byte[] pdf(Map<String, Object> r) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        com.lowagie.text.Document d = new com.lowagie.text.Document();
        PdfWriter.getInstance(d, out);
        d.open();
        d.add(new Paragraph("Monthly Financial Report — " + r.get("period")));
        d.add(new Paragraph(" "));
        for (var e : r.entrySet()) {
            if (e.getKey().equals("revenueByBusiness")) continue;
            d.add(new Paragraph(e.getKey() + ": " + e.getValue()));
        }
        d.add(new Paragraph(" "));
        d.add(new Paragraph("Revenue by business:"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) r.get("revenueByBusiness");
        for (Map<String, Object> row : rows) d.add(new Paragraph("  " + row.get("business_name") + ": revenue " + row.get("revenue") + ", expenses " + row.get("expenses")));
        d.close();
        return out.toByteArray();
    }
}
