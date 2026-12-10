package com.fbn.audit;

import com.fbn.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
public class AuditLog extends BaseEntity {
    private UUID userId;
    private String action;
    private String entityType;
    private UUID entityId;
    @JdbcTypeCode(SqlTypes.JSON)
    private String oldValues;
    @JdbcTypeCode(SqlTypes.JSON)
    private String newValues;
    private String ipAddress;
    private String userAgent;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
