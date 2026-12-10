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
@Table(name = "login_history")
@Getter
@Setter
public class LoginHistory extends BaseEntity {
    private UUID userId;
    private String email;
    private boolean success;
    private String failureReason;
    private String ipAddress;
    private String userAgent;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant createdAt;
}
