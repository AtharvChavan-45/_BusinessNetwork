package com.fbn.user;

import com.fbn.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "roles")
@Getter
@Setter
public class Role extends BaseEntity {
    @Enumerated(EnumType.STRING)
    private RoleName roleName;
    private String description;
}
