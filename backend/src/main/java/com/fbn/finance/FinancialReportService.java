package com.fbn.finance;

import com.fbn.common.Money;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Financial statements computed directly from posted journal lines (single source of truth). */
@Service
@Transactional(readOnly = true)
public class FinancialReportService {
    private final JdbcTemplate jdbc;

    public FinancialReportService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record AccountBalance(String code, String name, String type, String normalBalance, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}

    /** Balances per account for entries dated within [from, to] (from = null → since inception). */
    public List<AccountBalance> balances(LocalDate from, LocalDate to, UUID businessId) {
        String sql = """
                SELECT a.account_code, a.account_name, a.account_type, a.normal_balance,
                       COALESCE(SUM(l.debit_amount),0) AS dr, COALESCE(SUM(l.credit_amount),0) AS cr
                  FROM chart_of_accounts a
                  LEFT JOIN journal_entry_lines l ON l.account_id = a.id
                       AND (?::uuid IS NULL OR l.business_id = ?::uuid)
                       AND EXISTS (SELECT 1 FROM journal_entries j WHERE j.id = l.journal_entry_id
                                    AND (?::date IS NULL OR j.entry_date >= ?::date) AND j.entry_date <= ?::date)
                 GROUP BY a.account_code, a.account_name, a.account_type, a.normal_balance
                 ORDER BY a.account_code
                """;
        String b = businessId == null ? null : businessId.toString();
        return jdbc.query(sql, (rs, i) -> {
            BigDecimal dr = rs.getBigDecimal("dr"), cr = rs.getBigDecimal("cr");
            String nb = rs.getString("normal_balance");
            BigDecimal bal = "DEBIT".equals(nb) ? dr.subtract(cr) : cr.subtract(dr);
            return new AccountBalance(rs.getString("account_code"), rs.getString("account_name"), rs.getString("account_type"), nb,
                    Money.round(dr), Money.round(cr), Money.round(bal));
        }, b, b, from, from, to);
    }

    public Map<String, Object> trialBalance(LocalDate asOf) {
        List<AccountBalance> rows = balances(null, asOf, null).stream().filter(r -> r.debit().signum() != 0 || r.credit().signum() != 0).toList();
        BigDecimal dr = Money.ZERO, cr = Money.ZERO;
        List<Map<String, Object>> out = new ArrayList<>();
        for (AccountBalance r : rows) {
            BigDecimal net = r.debit().subtract(r.credit());
            BigDecimal d = net.signum() > 0 ? net : Money.ZERO, c = net.signum() < 0 ? net.negate() : Money.ZERO;
            dr = dr.add(d);
            cr = cr.add(c);
            out.add(Map.of("code", r.code(), "name", r.name(), "type", r.type(), "debit", d, "credit", c));
        }
        return Map.of("asOf", asOf, "rows", out, "totalDebit", dr, "totalCredit", cr, "balanced", dr.compareTo(cr) == 0);
    }

    public Map<String, Object> incomeStatement(LocalDate from, LocalDate to, UUID businessId) {
        List<AccountBalance> rows = balances(from, to, businessId);
        List<AccountBalance> revenue = rows.stream().filter(r -> "REVENUE".equals(r.type()) && r.balance().signum() != 0).toList();
        List<AccountBalance> expenses = rows.stream().filter(r -> "EXPENSE".equals(r.type()) && r.balance().signum() != 0).toList();
        // contra-revenue (refunds) has DEBIT normal balance -> subtract
        BigDecimal totalRevenue = revenue.stream().map(r -> "DEBIT".equals(r.normalBalance()) ? r.balance().negate() : r.balance()).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal totalExpenses = expenses.stream().map(AccountBalance::balance).reduce(Money.ZERO, BigDecimal::add);
        return Map.of("from", from, "to", to, "revenue", revenue, "expenses", expenses, "totalRevenue", totalRevenue,
                "totalExpenses", totalExpenses, "netProfit", totalRevenue.subtract(totalExpenses));
    }

    public Map<String, Object> balanceSheet(LocalDate asOf) {
        List<AccountBalance> rows = balances(null, asOf, null);
        List<AccountBalance> assets = rows.stream().filter(r -> "ASSET".equals(r.type()) && r.balance().signum() != 0).toList();
        List<AccountBalance> liabilities = rows.stream().filter(r -> "LIABILITY".equals(r.type()) && r.balance().signum() != 0).toList();
        List<AccountBalance> equity = rows.stream().filter(r -> "EQUITY".equals(r.type()) && r.balance().signum() != 0).toList();
        BigDecimal totalAssets = assets.stream().map(r -> "CREDIT".equals(r.normalBalance()) ? r.balance().negate() : r.balance()).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal totalLiabilities = liabilities.stream().map(AccountBalance::balance).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal totalEquity = equity.stream().map(AccountBalance::balance).reduce(Money.ZERO, BigDecimal::add);
        // current-period earnings not yet closed to retained earnings
        BigDecimal revenue = rows.stream().filter(r -> "REVENUE".equals(r.type())).map(r -> "DEBIT".equals(r.normalBalance()) ? r.balance().negate() : r.balance()).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal expense = rows.stream().filter(r -> "EXPENSE".equals(r.type())).map(AccountBalance::balance).reduce(Money.ZERO, BigDecimal::add);
        BigDecimal unclosed = revenue.subtract(expense);
        BigDecimal liabEq = totalLiabilities.add(totalEquity).add(unclosed);
        return Map.of("asOf", asOf, "assets", assets, "liabilities", liabilities, "equity", equity, "totalAssets", totalAssets,
                "totalLiabilities", totalLiabilities, "totalEquity", totalEquity, "currentEarnings", unclosed,
                "totalLiabilitiesAndEquity", liabEq, "balanced", totalAssets.compareTo(liabEq) == 0);
    }

    /** Direct-method cash flow: money movements in cash/bank/UPI/gateway accounts grouped by transaction type. */
    public Map<String, Object> cashFlow(LocalDate from, LocalDate to) {
        String sql = """
                SELECT t.transaction_type, t.direction, COALESCE(SUM(t.amount),0) AS total
                  FROM transactions t
                 WHERE t.direction IN ('IN','OUT') AND (t.transaction_date AT TIME ZONE 'Asia/Kolkata')::date BETWEEN ? AND ?
                 GROUP BY t.transaction_type, t.direction ORDER BY t.transaction_type
                """;
        List<Map<String, Object>> lines = new ArrayList<>();
        BigDecimal operating = Money.ZERO, investing = Money.ZERO, financing = Money.ZERO;
        for (Map<String, Object> r : jdbc.queryForList(sql, from, to)) {
            String type = (String) r.get("transaction_type");
            BigDecimal amt = Money.round((BigDecimal) r.get("total"));
            BigDecimal signed = "IN".equals(r.get("direction")) ? amt : amt.negate();
            String section = switch (type) {
                case "ASSET_PURCHASE" -> "INVESTING";
                case "CAPITAL_RECEIPT", "SHAREHOLDER_LOAN", "DIVIDEND_PAYMENT" -> "FINANCING";
                default -> "OPERATING";
            };
            switch (section) {
                case "INVESTING" -> investing = investing.add(signed);
                case "FINANCING" -> financing = financing.add(signed);
                default -> operating = operating.add(signed);
            }
            lines.add(Map.of("section", section, "type", type, "direction", r.get("direction"), "amount", signed));
        }
        return Map.of("from", from, "to", to, "lines", lines, "operating", operating, "investing", investing, "financing", financing,
                "netChange", operating.add(investing).add(financing));
    }

    public List<Map<String, Object>> generalLedger(String accountCode, LocalDate from, LocalDate to) {
        String sql = """
                SELECT j.entry_date, j.entry_number, j.description AS entry_description, l.description, l.debit_amount, l.credit_amount,
                       a.normal_balance, b.business_name
                  FROM journal_entry_lines l
                  JOIN journal_entries j ON j.id = l.journal_entry_id
                  JOIN chart_of_accounts a ON a.id = l.account_id
                  LEFT JOIN businesses b ON b.id = l.business_id
                 WHERE a.account_code = ? AND j.entry_date BETWEEN ? AND ?
                 ORDER BY j.entry_date, j.entry_number
                """;
        BigDecimal opening = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN a.normal_balance='DEBIT' THEN l.debit_amount - l.credit_amount ELSE l.credit_amount - l.debit_amount END),0)
                  FROM journal_entry_lines l JOIN journal_entries j ON j.id = l.journal_entry_id JOIN chart_of_accounts a ON a.id = l.account_id
                 WHERE a.account_code = ? AND j.entry_date < ?
                """, BigDecimal.class, accountCode, from);
        BigDecimal running = Money.round(opening);
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(Map.of("entryDate", from, "entryNumber", "", "description", "Opening balance", "debit", Money.ZERO, "credit", Money.ZERO, "balance", running));
        for (Map<String, Object> r : jdbc.queryForList(sql, accountCode, from, to)) {
            BigDecimal d = (BigDecimal) r.get("debit_amount"), c = (BigDecimal) r.get("credit_amount");
            running = running.add("DEBIT".equals(r.get("normal_balance")) ? d.subtract(c) : c.subtract(d));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("entryDate", r.get("entry_date"));
            m.put("entryNumber", r.get("entry_number"));
            m.put("description", Objects.toString(r.get("description"), (String) r.get("entry_description")));
            m.put("business", r.get("business_name"));
            m.put("debit", d);
            m.put("credit", c);
            m.put("balance", Money.round(running));
            out.add(m);
        }
        return out;
    }

    public BigDecimal accountBalance(String code, LocalDate asOf) {
        return balances(null, asOf, null).stream().filter(b -> b.code().equals(code)).map(AccountBalance::balance).findFirst().orElse(Money.ZERO);
    }

    /** Sum of balances of a set of accounts for entries in [from, to]. */
    public BigDecimal periodTotal(Collection<String> codes, LocalDate from, LocalDate to) {
        return balances(from, to, null).stream().filter(b -> codes.contains(b.code())).map(AccountBalance::balance).reduce(Money.ZERO, BigDecimal::add);
    }

    public List<Map<String, Object>> revenueByBusiness(LocalDate from, LocalDate to) {
        return jdbc.queryForList("""
                SELECT b.id AS business_id, b.business_name,
                       COALESCE(SUM(CASE WHEN a.account_type='REVENUE' THEN (CASE WHEN a.normal_balance='CREDIT' THEN l.credit_amount - l.debit_amount ELSE l.credit_amount - l.debit_amount END) ELSE 0 END),0) AS revenue,
                       COALESCE(SUM(CASE WHEN a.account_type='EXPENSE' THEN l.debit_amount - l.credit_amount ELSE 0 END),0) AS expenses
                  FROM businesses b
                  LEFT JOIN journal_entry_lines l ON l.business_id = b.id
                       AND EXISTS (SELECT 1 FROM journal_entries j WHERE j.id = l.journal_entry_id AND j.entry_date BETWEEN ? AND ?)
                  LEFT JOIN chart_of_accounts a ON a.id = l.account_id
                 GROUP BY b.id, b.business_name ORDER BY b.business_name
                """, from, to);
    }

    public List<Map<String, Object>> monthlyTrend(LocalDate from, LocalDate to) {
        return jdbc.queryForList("""
                SELECT to_char(date_trunc('month', j.entry_date), 'YYYY-MM') AS month,
                       COALESCE(SUM(CASE WHEN a.account_type='REVENUE' THEN l.credit_amount - l.debit_amount ELSE 0 END),0) AS revenue,
                       COALESCE(SUM(CASE WHEN a.account_type='EXPENSE' THEN l.debit_amount - l.credit_amount ELSE 0 END),0) AS expenses
                  FROM journal_entry_lines l JOIN journal_entries j ON j.id = l.journal_entry_id JOIN chart_of_accounts a ON a.id = l.account_id
                 WHERE j.entry_date BETWEEN ? AND ?
                 GROUP BY 1 ORDER BY 1
                """, from, to);
    }

    public List<Map<String, Object>> dailyRevenue(LocalDate from, LocalDate to) {
        return jdbc.queryForList("""
                SELECT j.entry_date AS day, COALESCE(SUM(l.credit_amount - l.debit_amount),0) AS revenue
                  FROM journal_entry_lines l JOIN journal_entries j ON j.id = l.journal_entry_id JOIN chart_of_accounts a ON a.id = l.account_id
                 WHERE a.account_type = 'REVENUE' AND j.entry_date BETWEEN ? AND ?
                 GROUP BY j.entry_date ORDER BY j.entry_date
                """, from, to);
    }
}
