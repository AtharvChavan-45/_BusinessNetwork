package com.fbn.business;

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

public final class BusinessEntities {
    private BusinessEntities() {}

    @Entity(name = "Business")
    @Table(name = "businesses")
    @Getter
    @Setter
    public static class Business extends BaseEntity {
        private UUID companyId;
        private String businessName;
        private String businessCategory;
        private String description;
        private LocalDate startDate;
        private BigDecimal initialBudget;
        private UUID proposalId;
        private String status;
        private String imageUrl;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "BusinessProposal")
    @Table(name = "business_proposals")
    @Getter
    @Setter
    public static class BusinessProposal extends BaseEntity {
        private UUID proposedBy;
        private String businessName;
        private String businessCategory;
        private String description;
        private BigDecimal estimatedInvestment;
        private BigDecimal expectedRevenue;
        private BigDecimal expectedExpenses;
        private UUID approvalId;
        private UUID approvedBusinessId;
        private String status;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "BusinessCategory")
    @Table(name = "business_categories")
    @Getter
    @Setter
    public static class BusinessCategory extends BaseEntity {
        private String name;
        private String description;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "BusinessDiscussion")
    @Table(name = "business_discussions")
    @Getter
    @Setter
    public static class BusinessDiscussion extends BaseEntity {
        private UUID proposalId;
        private String title;
        private UUID createdBy;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    @Entity(name = "BusinessComment")
    @Table(name = "business_comments")
    @Getter
    @Setter
    public static class BusinessComment extends BaseEntity {
        private UUID discussionId;
        private UUID userId;
        private String comment;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }
}
