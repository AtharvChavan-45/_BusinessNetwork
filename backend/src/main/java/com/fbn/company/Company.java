package com.fbn.company;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "company")
@Getter
@Setter
public class Company extends BaseEntity {
    private String companyName;
    private String cin;
    private String pan;
    private String gstNumber;
    private String registeredAddress;
    private LocalDate incorporationDate;
    private BigDecimal authorizedCapital;
    private String status;
    @Version
    private long version;
    private Instant createdAt;
    @UpdateTimestamp
    private Instant updatedAt;
}
