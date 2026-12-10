package com.fbn.media;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface CatalogImageRepository extends JpaRepository<CatalogImage, UUID> {
    List<CatalogImage> findByOwnerTypeAndOwnerIdOrderBySortOrder(String ownerType, UUID ownerId);

    boolean existsByOwnerTypeAndOwnerId(String ownerType, UUID ownerId);

    @Modifying
    @Query("delete from CatalogImage i where i.ownerType = :ownerType and i.ownerId = :ownerId")
    void deleteByOwner(String ownerType, UUID ownerId);
}
