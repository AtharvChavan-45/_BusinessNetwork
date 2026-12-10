package com.fbn.finance;

import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.common.BaseEntity;
import com.fbn.common.Money;
import com.fbn.finance.FinanceRepositories.TransactionRepository;
import com.fbn.security.CurrentUser;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** Matches bank / gateway statement lines against posted transactions. */
@Service
public class ReconciliationService {
    @Entity(name = "Reconciliation")
    @Table(name = "payment_reconciliation")
    @Getter
    @Setter
    public static class Reconciliation extends BaseEntity {
        private UUID accountId;
        private UUID transactionId;
        private String gatewayReference;
        private String bankReference;
        private LocalDate statementDate;
        private BigDecimal expectedAmount;
        private BigDecimal actualAmount;
        private Instant reconciliationDate = Instant.now();
        private String reconciliationStatus;
        private String remarks;
        private UUID reconciledBy;
    }

    public interface ReconciliationRepository extends JpaRepository<Reconciliation, UUID> {
        List<Reconciliation> findAllByOrderByReconciliationDateDesc();
    }

    public record ReconcileRequest(@NotNull UUID accountId, String transactionNumber, @Size(max = 100) String bankReference,
                                   @Size(max = 100) String gatewayReference, @NotNull LocalDate statementDate,
                                   @NotNull BigDecimal actualAmount, @Size(max = 1000) String remarks) {}

    private final ReconciliationRepository repo;
    private final TransactionRepository transactions;
    private final FinancialAccountRepository accounts;
    private final AuditService audit;

    public ReconciliationService(ReconciliationRepository repo, TransactionRepository transactions, FinancialAccountRepository accounts, AuditService audit) {
        this.repo = repo;
        this.transactions = transactions;
        this.accounts = accounts;
        this.audit = audit;
    }

    @Transactional
    public Reconciliation reconcile(ReconcileRequest r) {
        accounts.findById(r.accountId()).orElseThrow(() -> ApiException.notFound("Financial account"));
        Reconciliation rec = new Reconciliation();
        rec.setAccountId(r.accountId());
        rec.setBankReference(r.bankReference());
        rec.setGatewayReference(r.gatewayReference());
        rec.setStatementDate(r.statementDate());
        rec.setActualAmount(Money.round(r.actualAmount()));
        rec.setRemarks(r.remarks());
        rec.setReconciledBy(CurrentUser.get().id());
        if (r.transactionNumber() != null && !r.transactionNumber().isBlank()) {
            FinancialTransaction t = transactions.findByTransactionNumber(r.transactionNumber().trim())
                    .orElseThrow(() -> ApiException.notFound("Transaction " + r.transactionNumber()));
            rec.setTransactionId(t.getId());
            BigDecimal expected = "OUT".equals(t.getDirection()) ? t.getAmount().negate() : t.getAmount();
            rec.setExpectedAmount(expected);
            rec.setReconciliationStatus(expected.compareTo(rec.getActualAmount()) == 0 ? "MATCHED" : "MISMATCH");
        } else {
            rec.setExpectedAmount(Money.ZERO);
            rec.setReconciliationStatus("UNMATCHED");
        }
        repo.saveAndFlush(rec);
        audit.log("RECONCILIATION", "Reconciliation", rec.getId(), Map.of("status", rec.getReconciliationStatus(), "amount", rec.getActualAmount()));
        return rec;
    }
}
