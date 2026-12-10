package com.fbn.approval;

import com.fbn.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ApprovalEntities {
    private ApprovalEntities() {}

    @Entity(name = "ApprovalPolicy")
    @Table(name = "approval_policies")
    @Getter
    @Setter
    public static class ApprovalPolicy extends BaseEntity {
        private String decisionType;
        private BigDecimal requiredPercentage;
        private BigDecimal delegatedLimit;
        private int votingPeriodDays;
        private boolean requiresBoardResolution;
        private boolean requiresShareholderResolution;
        private String statutoryNote;
        private String description;
        private UUID updatedBy;
        private Instant updatedAt;
    }

    @Entity(name = "Approval")
    @Table(name = "approvals")
    @Getter
    @Setter
    public static class Approval extends BaseEntity {
        @Enumerated(EnumType.STRING)
        private ApprovalType approvalType;
        private UUID referenceId;
        private String title;
        private String description;
        private BigDecimal amount;
        private UUID requestedBy;
        private BigDecimal requiredPercentage;
        private BigDecimal currentApprovalPercentage = BigDecimal.ZERO;
        private BigDecimal currentRejectionPercentage = BigDecimal.ZERO;
        private Instant recordDate;
        private Instant deadline;
        private String status = "PENDING";
        private String statutoryNote;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        private Instant completedAt;
    }

    @Entity(name = "EligibleVoter")
    @Table(name = "approval_eligible_voters")
    @Getter
    @Setter
    public static class EligibleVoter extends BaseEntity {
        private UUID approvalId;
        private UUID shareholderId;
        private long votingShares;
        private BigDecimal votingPower;
    }

    @Entity(name = "Vote")
    @Table(name = "votes")
    @Getter
    @Setter
    public static class Vote extends BaseEntity {
        private UUID approvalId;
        private UUID shareholderId;
        private long votingShares;
        private BigDecimal votingPower;
        private String voteChoice;
        private String comment;
        private String ipAddress;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant votedAt;
    }

    @Entity(name = "ApprovalHistory")
    @Table(name = "approval_history")
    @Getter
    @Setter
    public static class ApprovalHistory extends BaseEntity {
        private UUID approvalId;
        private String action;
        private String fromStatus;
        private String toStatus;
        private UUID actorUserId;
        private String details;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }
}
