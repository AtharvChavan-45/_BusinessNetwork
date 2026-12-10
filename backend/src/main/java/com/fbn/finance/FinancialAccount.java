package com.fbn.finance;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "financial_accounts")
@Getter
@Setter
public class FinancialAccount extends BaseEntity {
    private UUID companyId;
    private String accountName;
    private String accountType;
    private String accountNumberEncrypted;
    private String accountNumberLast4;
    private String bankName;
    private String ifsc;
    private UUID ledgerAccountId;
    private String status;
}
