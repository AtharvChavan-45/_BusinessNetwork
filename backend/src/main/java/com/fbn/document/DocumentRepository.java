package com.fbn.document;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {
    List<Document> findByDocumentGroupIdOrderByVersionNumberDesc(UUID groupId);
    Optional<Document> findTopByDocumentGroupIdOrderByVersionNumberDesc(UUID groupId);
    List<Document> findByReferenceTypeAndReferenceIdAndIsLatestTrue(String referenceType, UUID referenceId);

    @Query("""
            select d from Document d where d.isLatest = true
              and (:type is null or d.documentType = :type)
              and (:referenceType is null or d.referenceType = :referenceType)
              and (:referenceId is null or d.referenceId = :referenceId)
              and (:q is null or lower(d.documentName) like lower(concat('%', cast(:q as string), '%')))
              and d.accessLevel in :levels
              and (d.accessLevel <> 'OWNER_ONLY' or d.ownerUserId = :userId or :admin = true)
            """)
    Page<Document> search(@Param("type") String type, @Param("referenceType") String referenceType,
                          @Param("referenceId") UUID referenceId, @Param("q") String q,
                          @Param("levels") List<String> levels, @Param("userId") UUID userId,
                          @Param("admin") boolean admin, Pageable pageable);

    @Query("select d from Document d where d.isLatest = true and d.expiryDate is not null and d.expiryDate <= :until order by d.expiryDate")
    List<Document> expiringBefore(@Param("until") LocalDate until);
}
