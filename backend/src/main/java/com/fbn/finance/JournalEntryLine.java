package com.fbn.finance;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Immutable
@Table(name = "journal_entry_lines")
@Getter
@Setter
public class JournalEntryLine extends BaseEntity {
    private UUID journalEntryId;
    private UUID accountId;
    private UUID businessId;
    private String entryType;
    private BigDecimal debitAmount;
    private BigDecimal creditAmount;
    private String description;
}
