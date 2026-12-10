package com.fbn.catalog;

import com.fbn.catalog.CatalogEntities.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class CatalogRepositories {
    private CatalogRepositories() {}

    public interface ServiceRepository extends JpaRepository<ServiceOffering, UUID> {
        List<ServiceOffering> findByBusinessIdOrderByServiceName(UUID businessId);

        @Query("""
                select s from ServiceOffering s, Business b where s.businessId = b.id and s.status = 'ACTIVE' and b.status = 'ACTIVE'
                  and (:businessId is null or s.businessId = :businessId)
                  and (:category is null or b.businessCategory = :category)
                  and (:q is null or lower(s.serviceName) like lower(concat('%', cast(:q as string), '%'))
                       or lower(s.description) like lower(concat('%', cast(:q as string), '%'))
                       or lower(b.businessName) like lower(concat('%', cast(:q as string), '%')))
                order by b.businessName, s.serviceName
                """)
        List<ServiceOffering> searchActive(@Param("q") String q, @Param("businessId") UUID businessId, @Param("category") String category);

        List<ServiceOffering> findAllByOrderByServiceName();
    }

    public interface ServiceAssetRepository extends JpaRepository<ServiceAsset, UUID> {
        List<ServiceAsset> findByServiceId(UUID serviceId);
        List<ServiceAsset> findByAssetId(UUID assetId);
        void deleteByServiceId(UUID serviceId);
    }

    public interface AssetRepository extends JpaRepository<Asset, UUID> {
        List<Asset> findAllByOrderByAssetCode();
        List<Asset> findByBusinessIdOrderByAssetCode(UUID businessId);

        /** Locks asset rows in a deterministic (id) order to avoid deadlocks between concurrent bookings. */
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select a from Asset a where a.id in :ids order by a.id")
        List<Asset> lockAll(@Param("ids") Collection<UUID> ids);

        @Query("select a from Asset a where a.status not in ('RETIRED','SOLD') and a.nextMaintenanceDate is not null and a.nextMaintenanceDate <= :until")
        List<Asset> maintenanceDue(@Param("until") LocalDate until);

        @Query("select a from Asset a where a.status not in ('RETIRED','SOLD') and a.insuranceExpiry is not null and a.insuranceExpiry <= :until")
        List<Asset> insuranceExpiring(@Param("until") LocalDate until);
    }

    public interface MaintenanceRepository extends JpaRepository<AssetMaintenance, UUID> {
        List<AssetMaintenance> findByAssetIdOrderByMaintenanceDateDesc(UUID assetId);

        @Query("select coalesce(sum(m.cost),0) from AssetMaintenance m where m.status = 'COMPLETED' and m.maintenanceDate between :from and :to")
        java.math.BigDecimal completedCost(@Param("from") LocalDate from, @Param("to") LocalDate to);
    }

    public interface AssetDocumentRepository extends JpaRepository<AssetDocument, UUID> {
        List<AssetDocument> findByAssetIdOrderByUploadedAtDesc(UUID assetId);

        @Query("select d from AssetDocument d where d.expiryDate is not null and d.expiryDate <= :until")
        List<AssetDocument> expiring(@Param("until") LocalDate until);
    }

    public interface ReservationRepository extends JpaRepository<Reservation, UUID> {
        @Query("""
                select r from Reservation r where r.assetId in :assetIds and r.status in ('RESERVED','BLOCKED')
                  and r.startTime < :end and r.endTime > :start
                """)
        List<Reservation> overlapping(@Param("assetIds") Collection<UUID> assetIds, @Param("start") Instant start, @Param("end") Instant end);

        List<Reservation> findByBookingId(UUID bookingId);

        @Modifying
        @Query("update Reservation r set r.status = 'RELEASED' where r.bookingId = :bookingId and r.status = 'RESERVED'")
        int releaseForBooking(@Param("bookingId") UUID bookingId);

        @Query("select r from Reservation r where r.assetId = :assetId and r.status in ('RESERVED','BLOCKED') order by r.startTime desc")
        List<Reservation> forAsset(@Param("assetId") UUID assetId);
    }
}
