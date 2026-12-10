package com.fbn.booking;

import com.fbn.booking.BookingEntities.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class BookingRepositories {
    private BookingRepositories() {}

    public interface BookingRepository extends JpaRepository<Booking, UUID> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select b from Booking b where b.id = :id")
        Optional<Booking> findForUpdate(@Param("id") UUID id);

        @Query("""
                select b from Booking b where (:customerId is null or b.customerId = :customerId)
                  and (:businessId is null or b.businessId = :businessId)
                  and (:status is null or b.bookingStatus = :status)
                  and (cast(:from as timestamp) is null or b.serviceStart >= :from)
                  and (cast(:to as timestamp) is null or b.serviceStart < :to)
                  and (:q is null or lower(b.bookingNumber) like lower(concat('%', cast(:q as string), '%')))
                """)
        Page<Booking> search(@Param("customerId") UUID customerId, @Param("businessId") UUID businessId, @Param("status") String status,
                             @Param("from") Instant from, @Param("to") Instant to, @Param("q") String q, Pageable pageable);

        @Query("select b from Booking b where b.serviceStart < :to and b.serviceEnd > :from and b.bookingStatus in ('PENDING','CONFIRMED','IN_PROGRESS','COMPLETED') order by b.serviceStart")
        List<Booking> inRange(@Param("from") Instant from, @Param("to") Instant to);
    }

    public interface BookingItemRepository extends JpaRepository<BookingItem, UUID> {
        List<BookingItem> findByBookingId(UUID bookingId);
    }

    public interface BookingAssignmentRepository extends JpaRepository<BookingAssignment, UUID> {
        List<BookingAssignment> findByBookingId(UUID bookingId);
        boolean existsByBookingIdAndWorkerId(UUID bookingId, UUID workerId);
    }

    public interface PaymentRepository extends JpaRepository<Payment, UUID> {
        Optional<Payment> findByIdempotencyKey(String key);
        Optional<Payment> findByGatewayAndGatewayOrderId(String gateway, String orderId);
        List<Payment> findByBookingIdOrderByCreatedAt(UUID bookingId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select p from Payment p where p.id = :id")
        Optional<Payment> findForUpdate(@Param("id") UUID id);

        @Query("""
                select p from Payment p where (:customerId is null or p.customerId = :customerId)
                  and (:status is null or p.paymentStatus = :status)
                """)
        Page<Payment> search(@Param("customerId") UUID customerId, @Param("status") String status, Pageable pageable);
    }
}
