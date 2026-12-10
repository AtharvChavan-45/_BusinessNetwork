package com.fbn.auth;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_tokens")
@Getter
@Setter
public class UserToken extends BaseEntity {
    private UUID userId;
    private String tokenHash;
    private String purpose;
    private Instant expiresAt;
    private Instant usedAt;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
