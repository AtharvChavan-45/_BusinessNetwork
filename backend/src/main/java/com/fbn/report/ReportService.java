package com.fbn.report;

import com.fbn.common.ApiException;
import com.fbn.finance.FinancialReportService;
import com.fbn.security.AuthUser;
import com.fbn.shareholder.OwnershipService;
import com.fbn.user.RoleName;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Tabular reports for CSV/PDF export, each with its own role restriction. */
@Service
public class ReportService {
    private static final Set<RoleName> FINANCE = EnumSet.of(RoleName.ACCOUNTANT, RoleName.ADMIN, RoleName.SUPER_ADMIN);
    private static final Set<RoleName> OWNERS = EnumSet.of(RoleName.SHAREHOLDER, RoleName.ACCOUNTANT, RoleName.ADMIN, RoleName.SUPER_ADMIN);
    private static final Set<RoleName> ADMINS = EnumSet.of(RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT);

    private final JdbcTemplate jdbc;
    private final FinancialReportService fin;
    private final OwnershipService ownership;

    public ReportService(JdbcTemplate jdbc, FinancialReportService fin, OwnershipService ownership) {
        this.jdbc = jdbc;
        this.fin = fin;
        this.ownership = ownership;
    }

    public record Report(String title, List<Map<String, Object>> rows, List<String> columns) {}

    public static final Map<String, String> CATALOG = new LinkedHashMap<>();
    static {
        CATALOG.put("transactions", "Transactions");
        CATALOG.put("income-statement", "Income statement");
        CATALOG.put("balance-sheet", "Balance sheet");
        CATALOG.put("trial-balance", "Trial balance");
        CATALOG.put("cash-flow", "Cash flow");
        CATALOG.put("revenue-by-business", "Revenue by business");
        CATALOG.put("monthly-trend", "Monthly revenue & expenses");
        CATALOG.put("cap-table", "Shareholding (cap table)");
        CATALOG.put("bookings", "Bookings");
        CATALOG.put("expenses", "Expenses");
        CATALOG.put("salaries", "Salaries");
        CATALOG.put("attendance", "Attendance");
        CATALOG.put("assets", "Assets & depreciation");
        CATALOG.put("approvals", "Approvals & votes");
        CATALOG.put("distributions", "Profit distributions");
    }

    @Transactional(readOnly = true)
    public Report build(String key, LocalDate from, LocalDate to, UUID businessId, AuthUser me, ZoneId zone) {
        LocalDate f = from == null ? LocalDate.now(zone).withDayOfMonth(1) : from;
        LocalDate t = to == null ? LocalDate.now(zone) : to;
        if (t.isBefore(f)) throw ApiException.badRequest("'to' is before 'from'");
        String title = CATALOG.get(key);
        if (title == null) throw ApiException.notFound("Report " + key);
        title = title + " (" + f + " to " + t + ")";
        List<Map<String, Object>> rows = switch (key) {
            case "transactions" -> {
                require(me, OWNERS);
                yield jdbc.queryForList("""
                        SELECT t.transaction_number, t.transaction_date, t.transaction_type, t.direction, t.amount, t.payment_method,
                               t.category, b.business_name AS business, t.description, t.reference_number, t.status,
                               CASE WHEN t.verified_at IS NULL THEN 'NO' ELSE 'YES' END AS verified
                        FROM transactions t LEFT JOIN businesses b ON b.id = t.business_id
                        WHERE t.transaction_date >= ? AND t.transaction_date < ? AND (?::uuid IS NULL OR t.business_id = ?::uuid)
                        ORDER BY t.transaction_date
                        """, start(f, zone), start(t.plusDays(1), zone), businessId, businessId);
            }
            case "income-statement" -> {
                require(me, OWNERS);
                yield statementRows(fin.incomeStatement(f, t, businessId));
            }
            case "balance-sheet" -> {
                require(me, OWNERS);
                yield statementRows(fin.balanceSheet(t));
            }
            case "trial-balance" -> {
                require(me, FINANCE);
                yield fin.balances(null, t, null).stream().map(b -> row("code", b.code(), "account", b.name(), "type", b.type(),
                        "debit", b.debit(), "credit", b.credit(), "balance", b.balance())).toList();
            }
            case "cash-flow" -> {
                require(me, OWNERS);
                yield statementRows(fin.cashFlow(f, t));
            }
            case "revenue-by-business" -> {
                require(me, OWNERS);
                yield fin.revenueByBusiness(f, t);
            }
            case "monthly-trend" -> {
                require(me, OWNERS);
                yield fin.monthlyTrend(f, t);
            }
            case "cap-table" -> {
                require(me, OWNERS);
                var ct = ownership.capTable(t);
                List<Map<String, Object>> list = new ArrayList<>();
                for (var h : ct.holders()) list.add(row("shareholder_code", h.shareholderCode(), "name", h.name(), "total_shares", h.totalShares(),
                        "voting_shares", h.votingShares(), "ownership_percent", h.ownershipPercent(), "voting_percent", h.votingPercent()));
                yield list;
            }
            case "bookings" -> {
                require(me, ADMINS);
                yield jdbc.queryForList("""
                        SELECT k.booking_number, k.booking_date, k.service_start, k.service_end, c.customer_code AS customer, b.business_name AS business,
                               k.total_amount, k.amount_paid, k.amount_refunded, k.booking_status, k.payment_status
                        FROM bookings k JOIN customers c ON c.id = k.customer_id JOIN businesses b ON b.id = k.business_id
                        WHERE k.service_start >= ? AND k.service_start < ? AND (?::uuid IS NULL OR k.business_id = ?::uuid)
                        ORDER BY k.service_start
                        """, start(f, zone), start(t.plusDays(1), zone), businessId, businessId);
            }
            case "expenses" -> {
                require(me, OWNERS);
                yield jdbc.queryForList("""
                        SELECT e.expense_number, e.expense_date, e.expense_category, e.description, e.vendor_name, e.amount, e.approved_amount,
                               e.approval_mode, e.status, b.business_name AS business
                        FROM expenses e LEFT JOIN businesses b ON b.id = e.business_id
                        WHERE e.expense_date BETWEEN ? AND ? AND (?::uuid IS NULL OR e.business_id = ?::uuid) ORDER BY e.expense_date
                        """, f, t, businessId, businessId);
            }
            case "salaries" -> {
                require(me, FINANCE);
                yield jdbc.queryForList("""
                        SELECT w.employee_code, u.full_name, s.period_start, s.period_end, s.salary_type, s.units, s.basic_amount, s.overtime_amount,
                               s.bonus, s.deduction, s.total_salary, s.payment_status, s.paid_at, s.payment_reference
                        FROM salary_records s JOIN workers w ON w.id = s.worker_id JOIN users u ON u.id = w.user_id
                        WHERE s.period_end >= ? AND s.period_start <= ? ORDER BY s.period_start, w.employee_code
                        """, f, t);
            }
            case "attendance" -> {
                require(me, ADMINS);
                yield jdbc.queryForList("""
                        SELECT w.employee_code, u.full_name, a.attendance_date, a.check_in, a.check_out, a.hours_worked, a.overtime_hours,
                               a.attendance_status, CASE WHEN a.verified_at IS NULL THEN 'NO' ELSE 'YES' END AS verified
                        FROM worker_attendance a JOIN workers w ON w.id = a.worker_id JOIN users u ON u.id = w.user_id
                        WHERE a.attendance_date BETWEEN ? AND ? ORDER BY a.attendance_date, w.employee_code
                        """, f, t);
            }
            case "assets" -> {
                require(me, OWNERS);
                yield jdbc.queryForList("""
                        SELECT a.asset_code, a.asset_name, a.asset_category, b.business_name AS business, a.total_quantity, a.purchase_date,
                               a.purchase_price, a.useful_life_months, a.salvage_value, a.current_condition, a.status,
                               a.next_maintenance_date, a.insurance_expiry
                        FROM assets a LEFT JOIN businesses b ON b.id = a.business_id ORDER BY a.asset_code
                        """);
            }
            case "approvals" -> {
                require(me, OWNERS);
                yield jdbc.queryForList("""
                        SELECT a.approval_type, a.title, a.amount, a.required_percentage, a.current_approval_percentage, a.status,
                               a.record_date, a.deadline, a.completed_at
                        FROM approvals a WHERE a.created_at >= ? AND a.created_at < ? ORDER BY a.created_at
                        """, start(f, zone), start(t.plusDays(1), zone));
            }
            case "distributions" -> {
                require(me, OWNERS);
                yield jdbc.queryForList("""
                        SELECT p.period_name, b.record_date, b.status AS batch_status, s.shareholder_code, d.shares_held, d.share_percentage,
                               d.proposed_amount, d.tds_amount, d.net_amount, d.payment_status, d.payment_date
                        FROM profit_distributions d JOIN distribution_batches b ON b.id = d.batch_id
                        JOIN financial_periods p ON p.id = d.financial_period_id JOIN shareholders s ON s.id = d.shareholder_id
                        ORDER BY b.record_date, s.shareholder_code
                        """);
            }
            default -> throw ApiException.notFound("Report " + key);
        };
        return new Report(title, rows, TableExporter.columnsOf(rows));
    }

    private static java.sql.Timestamp start(LocalDate d, ZoneId zone) { return java.sql.Timestamp.from(d.atStartOfDay(zone).toInstant()); }

    private static void require(AuthUser me, Set<RoleName> allowed) {
        if (me.roles().stream().noneMatch(allowed::contains)) throw ApiException.forbidden("You are not allowed to export this report");
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Flattens a statement map ({section: [rows]}, {total: x}) into label/amount rows. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> statementRows(Map<String, Object> st) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var e : st.entrySet()) {
            Object v = e.getValue();
            if (v instanceof List<?> list) {
                out.add(row("section", e.getKey(), "item", "", "amount", ""));
                for (Object o : list) {
                    if (o instanceof FinancialReportService.AccountBalance b) out.add(row("section", e.getKey(), "item", b.code() + " " + b.name(), "amount", b.balance()));
                    else if (o instanceof Map<?, ?> m) {
                        Object label = m.containsKey("name") ? m.get("code") + " " + m.get("name")
                                : m.containsKey("type") ? m.get("section") + " / " + m.get("type") : String.valueOf(m.values().iterator().next());
                        Object amt = m.containsKey("balance") ? m.get("balance") : m.containsKey("amount") ? m.get("amount") : "";
                        out.add(row("section", e.getKey(), "item", label, "amount", amt));
                    }
                }
            } else if (v instanceof BigDecimal || v instanceof Number || v instanceof String || v instanceof Boolean || v instanceof LocalDate) {
                out.add(row("section", "summary", "item", e.getKey(), "amount", v));
            }
        }
        return out;
    }
}
