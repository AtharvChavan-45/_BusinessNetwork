package com.fbn.auth;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
@Getter
@Setter
public class RefreshToken extends BaseEntity {
    private UUID userId;
    private String tokenHash;
    private UUID familyId;
    private Instant issuedAt;
    private Instant expiresAt;
    private Instant revokedAt;
    private String revokeReason;
    private UUID replacedBy;
    private String ipAddress;
    private String userAgent;

    public boolean isActive() { return revokedAt == null && expiresAt.isAfter(Instant.now()); }
}
