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
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "journal_entries")
@Getter
@Setter
public class JournalEntry extends BaseEntity {
    private UUID companyId;
    private String entryNumber;
    private UUID transactionId;
    private LocalDate entryDate;
    private String description;
    private BigDecimal totalDebit;
    private BigDecimal totalCredit;
    private String sourceType;
    private UUID sourceId;
    private UUID reversalOfEntryId;
    private UUID correctionRequestId;
    private UUID createdBy;
    private String status = "POSTED";
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
