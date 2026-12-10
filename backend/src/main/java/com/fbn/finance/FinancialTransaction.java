package com.fbn.finance;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A posted money movement. Immutable (DB trigger); corrections create a REVERSAL transaction. */
@Entity
@Table(name = "transactions")
@Getter
@Setter
public class FinancialTransaction extends BaseEntity {
    private String transactionNumber;
    private UUID businessId;
    private UUID accountId;
    private String transactionType;
    private String direction;
    private BigDecimal amount;
    private String paymentMethod;
    private String referenceNumber;
    private String category;
    private String description;
    private String sourceType;
    private UUID sourceId;
    private UUID approvalId;
    private UUID receiptDocumentId;
    private UUID reversalOfId;
    private UUID createdBy;
    private UUID verifiedBy;
    private Instant verifiedAt;
    private Instant transactionDate;
    private String status = "POSTED";
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
