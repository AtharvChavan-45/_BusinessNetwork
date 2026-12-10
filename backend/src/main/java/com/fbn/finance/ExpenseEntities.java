package com.fbn.finance;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class ExpenseEntities {
    private ExpenseEntities() {}

    @Entity(name = "Expense")
    @Table(name = "expenses")
    @Getter
    @Setter
    public static class Expense extends BaseEntity {
        private String expenseNumber;
        private UUID businessId;
        private String expenseCategory;
        private String description;
        private String vendorName;
        private BigDecimal amount;
        private BigDecimal approvedAmount;
        private UUID quotationDocumentId;
        private UUID receiptDocumentId;
        private UUID assetId;
        private String approvalMode;
        private UUID approvalId;
        private UUID createdBy;
        private LocalDate expenseDate;
        private String status;
        private String rejectionReason;
        private UUID transactionId;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "ExpenseApproval")
    @Table(name = "expense_approvals")
    @Getter
    @Setter
    public static class ExpenseApproval extends BaseEntity {
        private UUID expenseId;
        private UUID approvalId;
        private UUID approverUserId;
        private String decision;
        private BigDecimal approvedAmount;
        private String reason;
        private String status = "FINAL";
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }
}
