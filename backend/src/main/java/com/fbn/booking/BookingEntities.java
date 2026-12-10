package com.fbn.booking;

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
import java.util.UUID;

public final class BookingEntities {
    private BookingEntities() {}

    @Entity(name = "Booking")
    @Table(name = "bookings")
    @Getter
    @Setter
    public static class Booking extends BaseEntity {
        private String bookingNumber;
        private UUID customerId;
        private UUID businessId;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant bookingDate;
        private Instant serviceStart;
        private Instant serviceEnd;
        private BigDecimal totalAmount;
        private BigDecimal amountPaid = BigDecimal.ZERO;
        private BigDecimal amountRefunded = BigDecimal.ZERO;
        private String bookingStatus;
        private String paymentStatus = "UNPAID";
        private String notes;
        private String eventLocation;
        private String cancellationReason;
        private UUID createdBy;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }

    @Entity(name = "BookingItem")
    @Table(name = "booking_items")
    @Getter
    @Setter
    public static class BookingItem extends BaseEntity {
        private UUID bookingId;
        private UUID serviceId;
        private String pricingType;
        private int quantity;
        private BigDecimal billableUnits;
        private BigDecimal unitPrice;
        private BigDecimal subtotal;
    }

    @Entity(name = "BookingAssignment")
    @Table(name = "booking_assignments")
    @Getter
    @Setter
    public static class BookingAssignment extends BaseEntity {
        private UUID bookingId;
        private UUID workerId;
        private UUID assignedBy;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant assignedAt;
        private String assignmentStatus = "ASSIGNED";
    }

    @Entity(name = "Payment")
    @Table(name = "payments")
    @Getter
    @Setter
    public static class Payment extends BaseEntity {
        private String paymentNumber;
        private UUID bookingId;
        private UUID customerId;
        private UUID transactionId;
        private BigDecimal amount;
        private BigDecimal refundedAmount = BigDecimal.ZERO;
        private String paymentMethod;
        private String gateway;
        private String gatewayOrderId;
        private String gatewayReference;
        private String idempotencyKey;
        private String paymentStatus;
        private Instant paymentDate;
        private UUID receivedBy;
        private String failureReason;
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        @UpdateTimestamp
        private Instant updatedAt;
    }
}
