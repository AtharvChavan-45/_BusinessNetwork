package com.fbn.it;

import com.fbn.blockchain.BlockchainVerificationService;
import com.fbn.closing.ClosingEntities.PeriodRepository;
import com.fbn.closing.ClosingService;
import com.fbn.common.ApiException;
import com.fbn.distribution.DistributionService;
import com.fbn.finance.ExpenseService;
import com.fbn.finance.FinancialReportService;
import com.fbn.salary.SalaryService;
import com.fbn.shareholder.OwnershipService;
import com.fbn.support.RefundService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class BusinessRulesIntegrationTest extends IntegrationTestBase {
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    @Autowired FinancialReportService reports;
    @Autowired OwnershipService ownership;
    @Autowired BlockchainVerificationService chain;
    @Autowired com.fbn.blockchain.BlockchainPublisher publisher;
    @Autowired ClosingService closing;
    @Autowired PeriodRepository periods;
    @Autowired DistributionService distributions;
    @Autowired SalaryService salaries;
    @Autowired RefundService refunds;
    @Autowired ExpenseService expenses;

    @Test
    void doubleEntryLedgerIsBalanced() {
        var sums = jdbc.queryForMap("SELECT sum(debit_amount) d, sum(credit_amount) c FROM journal_entry_lines");
        assertThat((BigDecimal) sums.get("d")).isEqualByComparingTo((BigDecimal) sums.get("c"));
        assertThat(reports.trialBalance(LocalDate.now(IST)).get("balanced")).isEqualTo(true);
        assertThat(reports.balanceSheet(LocalDate.now(IST)).get("balanced")).isEqualTo(true);
    }

    @Test
    void ownershipComesOnlyFromRecordedShares() {
        var ct = ownership.capTable(LocalDate.now(IST));
        assertThat(ct.totalShares()).isEqualTo(100_000);
        assertThat(ct.holders()).extracting(h -> h.ownershipPercent().stripTrailingZeros().toPlainString())
                .containsExactlyInAnyOrder("20", "30", "10", "40");
        assertThat(ct.paidUpCapital()).isEqualByComparingTo("1000000");
    }

    @Test
    void weightedVotingOutcomes() {
        // F1 (20%) approved, F4 (40%) rejected -> 80% unreachable -> REJECTED
        assertThat(jdbc.queryForObject("SELECT status FROM approvals WHERE title LIKE '%Drone Spraying%'", String.class)).isEqualTo("REJECTED");
        // F3 (10%) + F1 (20%) approved -> 30%, still pending
        var pending = jdbc.queryForMap("SELECT status, current_approval_percentage p FROM approvals WHERE title LIKE '%Mobile Flour Mill%'");
        assertThat(pending.get("status")).isEqualTo("PENDING");
        assertThat((BigDecimal) pending.get("p")).isEqualByComparingTo("30");
    }

    @Test
    void approvedRecordsAreImmutableInTheDatabase() {
        assertThatThrownBy(() -> jdbc.update("UPDATE journal_entries SET description = 'tampered'"))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("FBN_");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM votes")).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE shareholdings SET number_of_shares = number_of_shares + 1"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE blockchain_outbox SET payload_hash = repeat('0', 64)"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_logs")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void localHashChainVerifiesAndDisabledModeNeverConfirms() {
        var r = chain.verifyLocal();
        assertThat(r.intact()).isTrue();
        assertThat(r.checked()).isGreaterThan(30);
        var status = chain.status();
        assertThat(status.get("mode")).isEqualTo("DISABLED");
        long recordsBefore = jdbc.queryForObject("SELECT count(*) FROM blockchain_records", Long.class);
        long confirmedBefore = jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status = 'CONFIRMED'", Long.class);
        publisher.publish();   // disabled network: must not confirm anything
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_records", Long.class)).isEqualTo(recordsBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status = 'CONFIRMED'", Long.class)).isEqualTo(confirmedBefore);
        assertThat(chain.verifyNetwork().available()).isFalse();
    }

    @Test
    void monthlyClosingIsIdempotent() {
        YearMonth prev = YearMonth.now(IST).minusMonths(1);
        long journalsBefore = jdbc.queryForObject("SELECT count(*) FROM journal_entries", Long.class);
        var r = as("accountant", () -> closing.close(prev, "MANUAL"));
        assertThat(r.alreadyClosed()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM journal_entries", Long.class)).isEqualTo(journalsBefore);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_closing_records WHERE run_key = ?", Long.class, prev.toString())).isEqualTo(1);
        assertThatThrownBy(() -> as("accountant", () -> closing.close(YearMonth.now(IST), "MANUAL"))).isInstanceOf(ApiException.class);
    }

    @Test
    void distributionCannotExceedDistributableProfit() {
        var period = periods.findAllByOrderByStartDateDesc().get(0);
        assertThatThrownBy(() -> as("accountant", () -> distributions.propose(new DistributionService.ProposeRequest(period.getId(),
                period.getDistributableProfit().add(new BigDecimal("1")), LocalDate.now(IST)))))
                .isInstanceOf(ApiException.class).hasMessageContaining("distributable");
    }

    @Test
    void workerCannotApproveOwnSalary() {
        // the seeder leaves the multi-role shareholder-worker F3's salary in DRAFT
        UUID draft = jdbc.queryForObject("""
                SELECT s.id FROM salary_records s JOIN workers w ON w.id = s.worker_id JOIN users u ON u.id = w.user_id
                WHERE u.email = 'f3@fbn-demo.local' AND s.payment_status = 'DRAFT'
                """, UUID.class);
        assertThatThrownBy(() -> as("f3", () -> salaries.approve(draft))).isInstanceOf(ApiException.class).hasMessageContaining("own salary");
        // the preparer cannot approve either
        assertThatThrownBy(() -> as("accountant", () -> salaries.approve(draft))).isInstanceOf(ApiException.class);
    }

    @Test
    void refundCannotExceedWhatWasPaid() {
        UUID payment = jdbc.queryForObject("""
                SELECT p.id FROM payments p JOIN customers c ON c.id = p.customer_id JOIN users u ON u.id = c.user_id
                WHERE u.email = 'customer1@fbn-demo.local' AND p.payment_status = 'SUCCESS' ORDER BY p.amount LIMIT 1
                """, UUID.class);
        BigDecimal paid = jdbc.queryForObject("SELECT amount FROM payments WHERE id = ?", BigDecimal.class, payment);
        assertThatThrownBy(() -> as("customer1", () -> refunds.request(new RefundService.RefundRequest(payment, paid.add(BigDecimal.ONE), "too much"))))
                .isInstanceOf(ApiException.class).hasMessageContaining("refunded");
    }

    @Test
    void expenseRequesterCannotApproveOwnRequest() {
        UUID pending = jdbc.queryForObject("SELECT id FROM expenses WHERE status = 'PENDING_APPROVAL' AND approval_mode = 'DELEGATED' LIMIT 1", UUID.class);
        assertThatThrownBy(() -> as("accountant", () -> expenses.decideDelegated(pending, new ExpenseService.DecisionRequest(true, null, "self"))))
                .isInstanceOf(ApiException.class).hasMessageContaining("own expense");
    }
}
