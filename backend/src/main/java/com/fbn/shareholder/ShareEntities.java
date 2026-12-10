package com.fbn.shareholder;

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

public final class ShareEntities {
    private ShareEntities() {}

    @Entity(name = "ShareClass")
    @Table(name = "share_classes")
    @Getter
    @Setter
    public static class ShareClass extends BaseEntity {
        private UUID companyId;
        private String className;
        private BigDecimal faceValue;
        private boolean votingRights;
        private boolean dividendRights;
        private Long authorizedShares;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "Shareholder")
    @Table(name = "shareholders")
    @Getter
    @Setter
    public static class Shareholder extends BaseEntity {
        private UUID companyId;
        private UUID userId;
        private String shareholderCode;
        private String shareholderType;
        private String panEncrypted;
        private String address;
        private LocalDate joinedAt;
        private String status;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "Investment")
    @Table(name = "investments")
    @Getter
    @Setter
    public static class Investment extends BaseEntity {
        private UUID shareholderId;
        private String investmentType;
        private BigDecimal amount;
        private String paymentMethod;
        private String paymentReference;
        private Instant investmentDate;
        private UUID transactionId;
        private String status;
        private String notes;
        private UUID recordedBy;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "ShareTransaction")
    @Table(name = "share_transactions")
    @Getter
    @Setter
    public static class ShareTransaction extends BaseEntity {
        private UUID shareholderId;
        private UUID shareClassId;
        private String transactionType;
        private long numberOfShares;
        private BigDecimal pricePerShare;
        private BigDecimal amount;
        private Instant transactionDate;
        private LocalDate effectiveDate;
        private UUID approvalId;
        private UUID investmentId;
        private UUID shareTransferId;
        private UUID resolutionDocumentId;
        private String certificateNumber;
        private Long distinctiveFrom;
        private Long distinctiveTo;
        private String status;
        private UUID requestedBy;
        private UUID recordedBy;
        private String notes;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "Shareholding")
    @Table(name = "shareholdings")
    @Getter
    @Setter
    public static class Shareholding extends BaseEntity {
        private UUID shareholderId;
        private UUID shareClassId;
        private long numberOfShares;
        private BigDecimal issuePrice;
        private LocalDate effectiveFrom;
        private LocalDate effectiveTo;
        private String status;
        private UUID sourceShareTransactionId;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "ShareTransfer")
    @Table(name = "share_transfers")
    @Getter
    @Setter
    public static class ShareTransfer extends BaseEntity {
        private UUID fromShareholderId;
        private UUID toShareholderId;
        private UUID shareClassId;
        private long numberOfShares;
        private LocalDate transferDate;
        private BigDecimal considerationAmount;
        private UUID approvalId;
        private UUID instrumentDocumentId;
        private boolean stampDutyPaid;
        private UUID requestedBy;
        private UUID recordedBy;
        private String status;
        private String notes;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "ShareholderAgreement")
    @Table(name = "shareholder_agreements")
    @Getter
    @Setter
    public static class ShareholderAgreement extends BaseEntity {
        private String agreementName;
        private int versionNumber;
        private UUID documentId;
        private LocalDate effectiveDate;
        private LocalDate expiryDate;
        private UUID uploadedBy;
        private String approvalStatus;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "ExitRequest")
    @Table(name = "shareholder_exit_requests")
    @Getter
    @Setter
    public static class ExitRequest extends BaseEntity {
        private UUID shareholderId;
        private String reason;
        private String proposedExitRoute;
        private String status;
        private String resolutionNotes;
        private UUID reviewedBy;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }
}
