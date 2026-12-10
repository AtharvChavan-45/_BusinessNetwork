package com.fbn.distribution;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class DistributionEntities {
    private DistributionEntities() {}

    @Entity(name = "DistributionBatch")
    @Table(name = "distribution_batches")
    @Getter
    @Setter
    public static class DistributionBatch extends BaseEntity {
        private UUID financialPeriodId;
        private LocalDate recordDate;
        private BigDecimal totalDistributable;
        private BigDecimal totalProposed;
        private BigDecimal tdsRate = BigDecimal.ZERO;
        private String status = "PROPOSED";
        private UUID accountingVerifiedBy;
        private Instant accountingVerifiedAt;
        private boolean legalCheckConfirmed;
        private String legalCheckNotes;
        private UUID boardResolutionDocumentId;
        private UUID approvalId;
        private UUID declarationEntryId;
        private UUID proposedBy;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "ProfitDistribution")
    @Table(name = "profit_distributions")
    @Getter
    @Setter
    public static class ProfitDistribution extends BaseEntity {
        private UUID batchId;
        private UUID financialPeriodId;
        private UUID shareholderId;
        private UUID shareClassId;
        private long sharesHeld;
        private BigDecimal sharePercentage;
        private BigDecimal proposedAmount;
        private BigDecimal approvedAmount;
        private BigDecimal tdsAmount = BigDecimal.ZERO;
        private BigDecimal netAmount;
        private UUID approvalId;
        private String paymentStatus = "PROPOSED";
        private Instant paymentDate;
        private String transactionReference;
        private UUID transactionId;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    public interface BatchRepository extends JpaRepository<DistributionBatch, UUID> {
        List<DistributionBatch> findAllByOrderByCreatedAtDesc();
        List<DistributionBatch> findByStatusIn(List<String> statuses);
    }

    public interface ProfitDistributionRepository extends JpaRepository<ProfitDistribution, UUID> {
        List<ProfitDistribution> findByBatchId(UUID batchId);
        List<ProfitDistribution> findByShareholderIdOrderByCreatedAtDesc(UUID shareholderId);
    }
}
