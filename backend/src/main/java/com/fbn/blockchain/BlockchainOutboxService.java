package com.fbn.blockchain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fbn.blockchain.BlockchainRepositories.OutboxRepository;
import com.fbn.common.Hashing;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Transactional outbox. Events are written in the SAME database transaction as the business change they
 * describe, so a committed change always has its event and a rolled-back change never does. Events are
 * linked into a local SHA-256 hash chain (tamper-evident even before network confirmation) and published to
 * Hyperledger Fabric asynchronously by {@link BlockchainPublisher}.
 *
 * Only hashes and minimal non-sensitive metadata go into payloads: never names, phone numbers, bank details,
 * passwords or document contents.
 */
@Service
public class BlockchainOutboxService {
    public static final ObjectMapper CANONICAL = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

    private final OutboxRepository repo;
    private final JdbcTemplate jdbc;

    public BlockchainOutboxService(OutboxRepository repo, JdbcTemplate jdbc) {
        this.repo = repo;
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent record(String eventType, String aggregateType, UUID aggregateId, Map<String, Object> payload) {
        // serialise chain appends; lock is released at commit/rollback
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtext('fbn_blockchain_outbox'))::text", String.class);
        Map<String, Object> body = new TreeMap<>(payload);
        body.put("eventType", eventType);
        body.put("aggregateType", aggregateType);
        body.put("aggregateId", aggregateId.toString());
        body.put("recordedAt", Instant.now().toString());
        String json = canonical(body);
        String payloadHash = Hashing.sha256(json);
        String previous = repo.findTopByOrderBySequenceNoDesc().map(OutboxEvent::getChainHash).orElse(null);
        long seq = jdbc.queryForObject("SELECT nextval('blockchain_outbox_seq')", Long.class);
        OutboxEvent e = new OutboxEvent();
        e.setEventType(eventType);
        e.setAggregateType(aggregateType);
        e.setAggregateId(aggregateId);
        e.setPayload(json);
        e.setPayloadHash(payloadHash);
        e.setPreviousHash(previous);
        e.setSequenceNo(seq);
        e.setChainHash(chainHash(previous, payloadHash, seq));
        e.setNextAttemptAt(Instant.now());
        return repo.save(e);
    }

    public static String chainHash(String previous, String payloadHash, long seq) {
        return Hashing.sha256((previous == null ? "GENESIS" : previous) + "|" + payloadHash + "|" + seq);
    }

    public static String canonical(Object o) {
        try {
            return CANONICAL.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
