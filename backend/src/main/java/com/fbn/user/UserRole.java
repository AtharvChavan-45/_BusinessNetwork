package com.fbn.user;

import com.fbn.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_roles")
@Getter
@Setter
public class UserRole extends BaseEntity {
    private UUID userId;
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "role_id")
    private Role role;
    private UUID assignedBy;
    @CreationTimestamp
    @jakarta.persistence.Column(updatable = false)
    private Instant assignedAt;
}
