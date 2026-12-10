package com.fbn.catalog;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class CatalogEntities {
    private CatalogEntities() {}

    @Entity(name = "ServiceOffering")
    @Table(name = "services")
    @Getter
    @Setter
    public static class ServiceOffering extends BaseEntity {
        private UUID businessId;
        private String serviceName;
        private String description;
        private String pricingType;
        private BigDecimal hourlyRate;
        private BigDecimal halfDayRate;
        private BigDecimal fullDayRate;
        private BigDecimal tripRate;
        private BigDecimal eventRate;
        private BigDecimal unitRate;
        private String customPricingNote;
        private int minQuantity = 1;
        private String unitLabel = "unit";
        private String status = "ACTIVE";
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "ServiceAsset")
    @Table(name = "service_assets")
    @Getter
    @Setter
    public static class ServiceAsset extends BaseEntity {
        private UUID serviceId;
        private UUID assetId;
        private int quantityRequired = 1;
    }

    @Entity(name = "Asset")
    @Table(name = "assets")
    @Getter
    @Setter
    public static class Asset extends BaseEntity {
        private UUID businessId;
        private String assetCode;
        private String assetName;
        private String assetCategory;
        private int totalQuantity = 1;
        private String registrationNumber;
        private LocalDate purchaseDate;
        private BigDecimal purchasePrice;
        private String ownershipType = "COMPANY_OWNED";
        private String legalOwner;
        private String currentCondition = "GOOD";
        private String insurancePolicyNumber;
        private LocalDate insuranceExpiry;
        private Integer usefulLifeMonths;
        private BigDecimal salvageValue = BigDecimal.ZERO;
        private LocalDate nextMaintenanceDate;
        private BigDecimal resaleValue;
        private LocalDate resaleDate;
        private UUID purchaseApprovalId;
        private String status = "AVAILABLE";
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "AssetMaintenance")
    @Table(name = "asset_maintenance")
    @Getter
    @Setter
    public static class AssetMaintenance extends BaseEntity {
        private UUID assetId;
        private String maintenanceType;
        private String description;
        private LocalDate maintenanceDate;
        private BigDecimal cost = BigDecimal.ZERO;
        private String serviceProvider;
        private LocalDate nextMaintenanceDate;
        private UUID expenseId;
        private String status = "SCHEDULED";
        private UUID createdBy;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "AssetDocument")
    @Table(name = "asset_documents")
    @Getter
    @Setter
    public static class AssetDocument extends BaseEntity {
        private UUID assetId;
        private UUID documentId;
        private String documentType;
        private String documentNumber;
        private LocalDate issueDate;
        private LocalDate expiryDate;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant uploadedAt;
    }

    @Entity(name = "Reservation")
    @Table(name = "availability")
    @Getter
    @Setter
    public static class Reservation extends BaseEntity {
        private UUID assetId;
        private UUID bookingId;
        private UUID bookingItemId;
        private Instant startTime;
        private Instant endTime;
        private int quantityReserved;
        private String status = "RESERVED";
        private String reason;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }
}
