package com.fbn.finance;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "chart_of_accounts")
@Getter
@Setter
public class ChartAccount extends BaseEntity {
    private UUID companyId;
    private String accountCode;
    private String accountName;
    private String accountType;
    private String normalBalance;
    private UUID parentId;
    private boolean isSystem;
    private boolean isActive;
}
