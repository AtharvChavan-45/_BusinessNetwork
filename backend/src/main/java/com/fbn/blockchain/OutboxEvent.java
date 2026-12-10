package com.fbn.blockchain;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "blockchain_outbox")
@Getter
@Setter
public class OutboxEvent extends BaseEntity {
    private String eventType;
    private String aggregateType;
    private UUID aggregateId;
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;
    private String payloadHash;
    private String previousHash;
    private String chainHash;
    private long sequenceNo;
    private String status = "PENDING";
    private int attempts;
    private String lastError;
    private Instant nextAttemptAt;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
    private Instant processedAt;
}
