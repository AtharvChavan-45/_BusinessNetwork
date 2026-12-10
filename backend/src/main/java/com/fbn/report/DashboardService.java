package com.fbn.report;

import com.fbn.config.FbnProperties;
import com.fbn.finance.FinancialReportService;
import com.fbn.security.AuthUser;
import com.fbn.shareholder.OwnershipService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;

/** Role dashboards. Each method returns only what that role is entitled to see. */
@Service
@Transactional(readOnly = true)
public class DashboardService {
    private final JdbcTemplate jdbc;
    private final FinancialReportService fin;
    private final OwnershipService ownership;
    private final FbnProperties props;

    public DashboardService(JdbcTemplate jdbc, FinancialReportService fin, OwnershipService ownership, FbnProperties props) {
        this.jdbc = jdbc;
        this.fin = fin;
        this.ownership = ownership;
        this.props = props;
    }

    private LocalDate today() { return LocalDate.now(props.zone()); }
    private Timestamp ts(LocalDate d) { return Timestamp.from(d.atStartOfDay(props.zone()).toInstant()); }
    private long count(String sql, Object... args) { Long n = jdbc.queryForObject(sql, Long.class, args); return n == null ? 0 : n; }
    private BigDecimal sum(String sql, Object... args) { BigDecimal n = jdbc.queryForObject(sql, BigDecimal.class, args); return n == null ? BigDecimal.ZERO : n; }

    private Map<String, Object> companyFinance() {
        LocalDate t = today(), monthStart = t.withDayOfMonth(1), yearAgo = monthStart.minusMonths(11);
        var is = fin.incomeStatement(monthStart, t, null);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("monthRevenue", is.get("totalRevenue"));
        m.put("monthExpenses", is.get("totalExpenses"));
        m.put("monthNetProfit", is.get("netProfit"));
        m.put("cashAndBank", fin.periodTotal(List.of("1000", "1010", "1020", "1030"), null, t));
        m.put("monthlyTrend", fin.monthlyTrend(yearAgo, t));
        m.put("revenueByBusiness", fin.revenueByBusiness(monthStart, t));
        m.put("dailyRevenue", fin.dailyRevenue(t.minusDays(29), t));
        return m;
    }

    public Map<String, Object> admin() {
        LocalDate t = today();
        Map<String, Object> m = new LinkedHashMap<>(companyFinance());
        m.put("users", count("SELECT count(*) FROM users WHERE status = 'ACTIVE'"));
        m.put("customers", count("SELECT count(*) FROM customers"));
        m.put("activeWorkers", count("SELECT count(*) FROM workers WHERE status = 'ACTIVE'"));
        m.put("activeBusinesses", count("SELECT count(*) FROM businesses WHERE status = 'ACTIVE'"));
        m.put("bookingsToday", count("SELECT count(*) FROM bookings WHERE service_start < ? AND service_end > ? AND booking_status IN ('CONFIRMED','IN_PROGRESS')", ts(t.plusDays(1)), ts(t)));
        m.put("pendingBookings", count("SELECT count(*) FROM bookings WHERE booking_status IN ('QUOTE_REQUESTED','PENDING')"));
        m.put("pendingApprovals", count("SELECT count(*) FROM approvals WHERE status = 'PENDING'"));
        m.put("openComplaints", count("SELECT count(*) FROM complaints WHERE status IN ('OPEN','ASSIGNED','IN_PROGRESS')"));
        m.put("pendingRefunds", count("SELECT count(*) FROM refunds WHERE refund_status IN ('REQUESTED','APPROVED')"));
        m.put("pendingLeaves", count("SELECT count(*) FROM employee_leaves WHERE status = 'PENDING'"));
        m.put("unverifiedWork", count("SELECT count(*) FROM work_assignments WHERE work_status = 'SUBMITTED'"));
        m.put("maintenanceDue", count("SELECT count(*) FROM assets WHERE next_maintenance_date <= ? AND status <> 'SOLD' AND status <> 'RETIRED'", t.plusDays(7)));
        m.put("bookingStatus", jdbc.queryForList("SELECT booking_status AS status, count(*) AS count FROM bookings GROUP BY booking_status ORDER BY 1"));
        m.put("upcomingBookings", jdbc.queryForList("""
                SELECT k.id, k.booking_number, k.service_start, k.service_end, k.booking_status, k.total_amount, c.full_name AS customer, b.business_name AS business
                FROM bookings k JOIN customers c ON c.id = k.customer_id JOIN businesses b ON b.id = k.business_id
                WHERE k.service_end >= now() AND k.booking_status IN ('PENDING','CONFIRMED','IN_PROGRESS') ORDER BY k.service_start LIMIT 10
                """));
        m.put("assetUtilization", jdbc.queryForList("""
                SELECT a.asset_name, a.total_quantity,
                       COALESCE(SUM(EXTRACT(EPOCH FROM (LEAST(r.end_time, ?) - GREATEST(r.start_time, ?))) / 3600 * r.quantity_reserved), 0) AS reserved_unit_hours
                FROM assets a LEFT JOIN availability r ON r.asset_id = a.id AND r.status = 'RESERVED' AND r.start_time < ? AND r.end_time > ?
                WHERE a.status <> 'SOLD' GROUP BY a.id, a.asset_name, a.total_quantity ORDER BY reserved_unit_hours DESC LIMIT 10
                """, ts(t.plusDays(1)), ts(t.minusDays(29)), ts(t.plusDays(1)), ts(t.minusDays(29))));
        return m;
    }

    public Map<String, Object> accountant() {
        LocalDate t = today();
        Map<String, Object> m = new LinkedHashMap<>(companyFinance());
        var tb = fin.trialBalance(t);
        m.put("trialBalanceBalanced", tb.get("balanced"));
        m.put("receivables", sum("SELECT COALESCE(SUM(total_amount - amount_paid), 0) FROM bookings WHERE booking_status IN ('CONFIRMED','IN_PROGRESS','COMPLETED') AND total_amount > amount_paid"));
        m.put("pendingExpenses", count("SELECT count(*) FROM expenses WHERE status = 'PENDING_APPROVAL'"));
        m.put("approvedUnpaidExpenses", count("SELECT count(*) FROM expenses WHERE status = 'APPROVED'"));
        m.put("salariesToApprove", count("SELECT count(*) FROM salary_records WHERE payment_status = 'DRAFT'"));
        m.put("salariesToPay", count("SELECT count(*) FROM salary_records WHERE payment_status = 'APPROVED'"));
        m.put("unverifiedTransactions", count("SELECT count(*) FROM transactions WHERE verified_at IS NULL"));
        m.put("pendingRefunds", count("SELECT count(*) FROM refunds WHERE refund_status IN ('REQUESTED','APPROVED')"));
        m.put("pendingCorrections", count("SELECT count(*) FROM journal_correction_requests WHERE status IN ('PENDING_APPROVAL','APPROVED')"));
        m.put("lastClosing", jdbc.queryForList("SELECT run_key, status, completed_at FROM financial_closing_records ORDER BY started_at DESC LIMIT 1"));
        m.put("recentTransactions", jdbc.queryForList("""
                SELECT id, transaction_number, transaction_date, transaction_type, direction, amount, payment_method, description
                FROM transactions ORDER BY transaction_date DESC LIMIT 10
                """));
        return m;
    }

    public Map<String, Object> shareholder(AuthUser me) {
        LocalDate t = today();
        Map<String, Object> m = new LinkedHashMap<>(companyFinance());
        var ct = ownership.capTable(t);
        m.put("capTable", ct);
        List<Map<String, Object>> sh = jdbc.queryForList("SELECT id, shareholder_code FROM shareholders WHERE user_id = ?", me.id());
        if (!sh.isEmpty()) {
            UUID shId = (UUID) sh.get(0).get("id");
            m.put("me", ct.holders().stream().filter(h -> h.shareholderId().equals(shId)).findFirst().orElse(null));
            m.put("myInvestments", sum("SELECT COALESCE(SUM(amount), 0) FROM investments WHERE shareholder_id = ? AND status <> 'REFUNDED'", shId));
            m.put("myDividendsPaid", sum("SELECT COALESCE(SUM(net_amount), 0) FROM profit_distributions WHERE shareholder_id = ? AND payment_status = 'PAID'", shId));
            m.put("pendingVotes", jdbc.queryForList("""
                    SELECT a.id, a.approval_type, a.title, a.amount, a.deadline, a.current_approval_percentage, a.required_percentage
                    FROM approvals a JOIN approval_eligible_voters v ON v.approval_id = a.id AND v.shareholder_id = ?
                    WHERE a.status = 'PENDING' AND NOT EXISTS (SELECT 1 FROM votes x WHERE x.approval_id = a.id AND x.shareholder_id = ?)
                    ORDER BY a.deadline
                    """, shId, shId));
        }
        m.put("activeBusinesses", jdbc.queryForList("SELECT id, business_name, status FROM businesses ORDER BY business_name"));
        m.put("recentApprovals", jdbc.queryForList("SELECT id, approval_type, title, status, current_approval_percentage, completed_at FROM approvals ORDER BY created_at DESC LIMIT 10"));
        m.put("latestPeriod", jdbc.queryForList("SELECT period_name, total_revenue, total_expenses, net_profit, distributable_profit, status FROM financial_periods ORDER BY start_date DESC LIMIT 1"));
        return m;
    }

    public Map<String, Object> worker(AuthUser me) {
        LocalDate t = today();
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> w = jdbc.queryForList("SELECT id, employee_code, designation, salary_type, base_rate FROM workers WHERE user_id = ?", me.id());
        if (w.isEmpty()) return Map.of("profile", Map.of());
        UUID wid = (UUID) w.get(0).get("id");
        m.put("profile", w.get(0));
        m.put("todayAssignments", jdbc.queryForList("""
                SELECT id, work_description, work_date, scheduled_start, scheduled_end, work_status FROM work_assignments
                WHERE worker_id = ? AND work_date = ? ORDER BY scheduled_start
                """, wid, t));
        m.put("upcomingAssignments", count("SELECT count(*) FROM work_assignments WHERE worker_id = ? AND work_date > ? AND work_status = 'ASSIGNED'", wid, t));
        m.put("todayAttendance", jdbc.queryForList("SELECT check_in, check_out, attendance_status FROM worker_attendance WHERE worker_id = ? AND attendance_date = ?", wid, t));
        m.put("monthDaysPresent", count("SELECT count(*) FROM worker_attendance WHERE worker_id = ? AND attendance_date >= ? AND attendance_status IN ('PRESENT','HALF_DAY')", wid, t.withDayOfMonth(1)));
        m.put("monthHours", sum("SELECT COALESCE(SUM(hours_worked), 0) FROM worker_attendance WHERE worker_id = ? AND attendance_date >= ?", wid, t.withDayOfMonth(1)));
        m.put("recentSalaries", jdbc.queryForList("SELECT id, period_start, period_end, total_salary, payment_status, paid_at FROM salary_records WHERE worker_id = ? ORDER BY period_start DESC LIMIT 6", wid));
        m.put("pendingLeaves", count("SELECT count(*) FROM employee_leaves WHERE worker_id = ? AND status = 'PENDING'", wid));
        return m;
    }

    public Map<String, Object> customer(AuthUser me) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> c = jdbc.queryForList("SELECT id, customer_code, full_name FROM customers WHERE user_id = ?", me.id());
        if (c.isEmpty()) return Map.of("profile", Map.of());
        UUID cid = (UUID) c.get(0).get("id");
        m.put("profile", c.get(0));
        m.put("upcomingBookings", jdbc.queryForList("""
                SELECT k.id, k.booking_number, k.service_start, k.service_end, k.booking_status, k.payment_status, k.total_amount, k.amount_paid, b.business_name
                FROM bookings k JOIN businesses b ON b.id = k.business_id
                WHERE k.customer_id = ? AND k.service_end >= now() AND k.booking_status NOT IN ('CANCELLED','REJECTED') ORDER BY k.service_start
                """, cid));
        m.put("totalBookings", count("SELECT count(*) FROM bookings WHERE customer_id = ?", cid));
        m.put("totalPaid", sum("SELECT COALESCE(SUM(amount_paid - amount_refunded), 0) FROM bookings WHERE customer_id = ?", cid));
        m.put("outstanding", sum("SELECT COALESCE(SUM(total_amount - amount_paid), 0) FROM bookings WHERE customer_id = ? AND booking_status IN ('CONFIRMED','IN_PROGRESS','COMPLETED') AND total_amount > amount_paid", cid));
        m.put("openComplaints", count("SELECT count(*) FROM complaints WHERE customer_id = ? AND status NOT IN ('CLOSED','REJECTED')", cid));
        m.put("refunds", jdbc.queryForList("SELECT refund_number, refund_amount, refund_status, created_at FROM refunds WHERE customer_id = ? ORDER BY created_at DESC LIMIT 5", cid));
        return m;
    }
}
