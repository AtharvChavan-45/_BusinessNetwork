package com.fbn.closing;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ClosingEntities {
    private ClosingEntities() {}

    @Entity(name = "FinancialPeriod")
    @Table(name = "financial_periods")
    @Getter
    @Setter
    public static class FinancialPeriod extends BaseEntity {
        private UUID companyId;
        private String periodName;
        private LocalDate startDate;
        private LocalDate endDate;
        private BigDecimal totalRevenue = BigDecimal.ZERO;
        private BigDecimal totalExpenses = BigDecimal.ZERO;
        private BigDecimal salaryExpense = BigDecimal.ZERO;
        private BigDecimal maintenanceExpense = BigDecimal.ZERO;
        private BigDecimal depreciation = BigDecimal.ZERO;
        private BigDecimal taxProvision = BigDecimal.ZERO;
        private BigDecimal reserveAmount = BigDecimal.ZERO;
        private BigDecimal netProfit = BigDecimal.ZERO;
        private BigDecimal distributableProfit = BigDecimal.ZERO;
        private String status = "OPEN";
        private Instant closedAt;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "ClosingRecord")
    @Table(name = "financial_closing_records")
    @Getter
    @Setter
    public static class ClosingRecord extends BaseEntity {
        private UUID financialPeriodId;
        private String runKey;
        private String status;
        private String triggeredBy;
        private UUID triggeredByUser;
        private UUID depreciationEntryId;
        @JdbcTypeCode(SqlTypes.JSON)
        private String reportJson;
        private UUID reportDocumentId;
        private String errorMessage;
        private Instant startedAt;
        private Instant completedAt;
    }

    public interface PeriodRepository extends JpaRepository<FinancialPeriod, UUID> {
        Optional<FinancialPeriod> findByCompanyIdAndStartDate(UUID companyId, LocalDate start);
        List<FinancialPeriod> findAllByOrderByStartDateDesc();
    }

    public interface ClosingRecordRepository extends JpaRepository<ClosingRecord, UUID> {
        Optional<ClosingRecord> findByRunKey(String runKey);
        Optional<ClosingRecord> findByFinancialPeriodId(UUID periodId);
        List<ClosingRecord> findAllByOrderByStartedAtDesc();
    }
}
