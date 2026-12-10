package com.fbn.support;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SupportEntities {
    private SupportEntities() {}

    @Entity(name = "Refund")
    @Table(name = "refunds")
    @Getter
    @Setter
    public static class Refund extends BaseEntity {
        private String refundNumber;
        private UUID paymentId;
        private UUID bookingId;
        private UUID customerId;
        private BigDecimal refundAmount;
        private String refundReason;
        private String refundReference;
        private UUID approvalId;
        private UUID approvedBy;
        private Instant approvedAt;
        private String rejectionReason;
        private String refundStatus = "REQUESTED";
        private Instant refundDate;
        private UUID transactionId;
        private UUID requestedBy;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "Complaint")
    @Table(name = "complaints")
    @Getter
    @Setter
    public static class Complaint extends BaseEntity {
        private String complaintNumber;
        private UUID raisedBy;
        private String complainantType;
        private UUID customerId;
        private UUID workerId;
        private UUID bookingId;
        private String complaintType;
        private String subject;
        private String description;
        private String priority = "MEDIUM";
        private UUID assignedTo;
        private String resolution;
        private String status = "OPEN";
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
        private Instant resolvedAt;
    }

    @Entity(name = "ComplaintHistory")
    @Table(name = "complaint_history")
    @Getter
    @Setter
    public static class ComplaintHistory extends BaseEntity {
        private UUID complaintId;
        private String action;
        private String fromStatus;
        private String toStatus;
        private String note;
        private UUID actorUserId;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
    }

    public interface RefundRepository extends JpaRepository<Refund, UUID> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select r from Refund r where r.id = :id")
        Optional<Refund> findForUpdate(@Param("id") UUID id);

        List<Refund> findByPaymentId(UUID paymentId);
        List<Refund> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);
        List<Refund> findAllByOrderByCreatedAtDesc();
    }

    public interface ComplaintRepository extends JpaRepository<Complaint, UUID> {
        List<Complaint> findByRaisedByOrderByCreatedAtDesc(UUID userId);
        List<Complaint> findByAssignedToOrderByCreatedAtDesc(UUID userId);
        List<Complaint> findAllByOrderByCreatedAtDesc();
    }

    public interface ComplaintHistoryRepository extends JpaRepository<ComplaintHistory, UUID> {
        List<ComplaintHistory> findByComplaintIdOrderByCreatedAt(UUID complaintId);
    }
}
