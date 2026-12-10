package com.fbn.blockchain;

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

public final class BlockchainRepositories {
    private BlockchainRepositories() {}

    public interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {
        Optional<OutboxEvent> findTopByOrderBySequenceNoDesc();

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select o from OutboxEvent o where o.status in ('PENDING','FAILED','SUBMITTED') and o.nextAttemptAt <= :now order by o.sequenceNo")
        List<OutboxEvent> findDue(@Param("now") Instant now, Pageable pageable);

        Page<OutboxEvent> findByStatus(String status, Pageable pageable);
        List<OutboxEvent> findAllByOrderBySequenceNo();
        long countByStatus(String status);
        List<OutboxEvent> findByAggregateTypeAndAggregateIdOrderBySequenceNo(String type, UUID id);
    }

    public interface RecordRepository extends JpaRepository<BlockchainRecord, UUID> {
        Optional<BlockchainRecord> findByOutboxId(UUID outboxId);
        Page<BlockchainRecord> findAll(Pageable pageable);
    }
}
