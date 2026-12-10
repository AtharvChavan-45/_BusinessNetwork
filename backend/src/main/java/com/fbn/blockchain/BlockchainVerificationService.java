package com.fbn.blockchain;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fbn.blockchain.BlockchainRepositories.OutboxRepository;
import com.fbn.blockchain.BlockchainRepositories.RecordRepository;
import com.fbn.common.Hashing;
import com.fbn.config.FbnProperties;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Independent verification. The local check recomputes every payload hash and chain link from the stored payloads;
 * the network check compares each confirmed record against what the Fabric ledger holds.
 */
@Service
public class BlockchainVerificationService {
    private static final ObjectMapper READER = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private final OutboxRepository outbox;
    private final RecordRepository records;
    private final LedgerNetwork network;
    private final JdbcTemplate jdbc;
    private final FbnProperties props;

    public BlockchainVerificationService(OutboxRepository outbox, RecordRepository records, LedgerNetwork network, JdbcTemplate jdbc, FbnProperties props) {
        this.outbox = outbox;
        this.records = records;
        this.network = network;
        this.jdbc = jdbc;
        this.props = props;
    }

    public record Issue(long sequenceNo, String eventType, String problem) {}
    public record LocalResult(boolean intact, int checked, List<Issue> issues, Instant checkedAt) {}
    public record NetworkResult(boolean available, int checked, int verified, int mismatched, int missing, String message, Instant checkedAt) {}

    @Transactional(readOnly = true)
    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", network.enabled() ? "FABRIC" : "DISABLED");
        m.put("enabled", network.enabled());
        m.put("network", props.blockchain().networkName());
        m.put("channel", props.blockchain().channel());
        m.put("chaincode", props.blockchain().chaincode());
        m.put("message", network.enabled()
                ? "Events are confirmed only after the Fabric peer reports a VALID commit."
                : "Blockchain network is DISABLED. Events are protected by the local SHA-256 hash chain only and are NOT on a blockchain.");
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String s : List.of("PENDING", "SUBMITTED", "CONFIRMED", "FAILED")) counts.put(s, outbox.countByStatus(s));
        m.put("counts", counts);
        m.put("records", records.count());
        m.put("verifiedRecords", jdbc.queryForObject("SELECT count(*) FROM blockchain_records WHERE verification_status = 'VERIFIED'", Long.class));
        m.put("mismatchedRecords", jdbc.queryForObject("SELECT count(*) FROM blockchain_records WHERE verification_status = 'MISMATCH'", Long.class));
        m.put("lastConfirmedAt", jdbc.queryForObject("SELECT max(confirmed_at) FROM blockchain_records", Instant.class));
        m.put("latestEvent", outbox.findTopByOrderBySequenceNoDesc().map(e -> Map.of("sequenceNo", e.getSequenceNo(), "chainHash", e.getChainHash())).orElse(null));
        return m;
    }

    @Transactional(readOnly = true)
    public LocalResult verifyLocal() {
        List<Issue> issues = new ArrayList<>();
        String previous = null;
        int n = 0;
        for (OutboxEvent e : outbox.findAllByOrderBySequenceNo()) {
            n++;
            String canonical;
            try {
                canonical = BlockchainOutboxService.canonical(READER.readValue(e.getPayload(), TreeMap.class));
            } catch (Exception ex) {
                issues.add(new Issue(e.getSequenceNo(), e.getEventType(), "Payload is not valid JSON"));
                previous = e.getChainHash();
                continue;
            }
            if (!Hashing.sha256(canonical).equals(e.getPayloadHash())) issues.add(new Issue(e.getSequenceNo(), e.getEventType(), "Payload hash does not match payload"));
            if (!Objects.equals(previous, e.getPreviousHash())) issues.add(new Issue(e.getSequenceNo(), e.getEventType(), "Broken link to previous event"));
            if (!BlockchainOutboxService.chainHash(e.getPreviousHash(), e.getPayloadHash(), e.getSequenceNo()).equals(e.getChainHash()))
                issues.add(new Issue(e.getSequenceNo(), e.getEventType(), "Chain hash does not match"));
            previous = e.getChainHash();
        }
        return new LocalResult(issues.isEmpty(), n, issues, Instant.now());
    }

    @Transactional
    public NetworkResult verifyNetwork() {
        if (!network.enabled()) return new NetworkResult(false, 0, 0, 0, 0, "Blockchain network is disabled; nothing can be verified on-chain.", Instant.now());
        int checked = 0, ok = 0, bad = 0, missing = 0;
        try {
            for (BlockchainRecord r : records.findAll(Sort.by("confirmedAt"))) {
                OutboxEvent e = outbox.findById(r.getOutboxId()).orElseThrow();
                checked++;
                var onChain = network.read(e.getSequenceNo());
                String status;
                if (onChain.isEmpty()) {
                    missing++;
                    status = "MISMATCH";
                } else if (onChain.get().chainHash().equals(e.getChainHash()) && onChain.get().payloadHash().equals(e.getPayloadHash())) {
                    ok++;
                    status = "VERIFIED";
                } else {
                    bad++;
                    status = "MISMATCH";
                }
                jdbc.update("UPDATE blockchain_records SET verification_status = ?, last_verified_at = now() WHERE id = ?", status, r.getId());
            }
        } catch (Exception ex) {
            return new NetworkResult(false, checked, ok, bad, missing, "Network verification failed: " + ex.getMessage(), Instant.now());
        }
        return new NetworkResult(true, checked, ok, bad, missing, bad + missing == 0 ? "All confirmed records match the ledger" : "Discrepancies found", Instant.now());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> events(String status, String eventType, int page, int size) {
        StringBuilder sql = new StringBuilder("""
                SELECT o.id, o.sequence_no, o.event_type, o.aggregate_type, o.aggregate_id, o.payload_hash, o.previous_hash, o.chain_hash,
                       o.status, o.attempts, o.last_error, o.created_at, o.processed_at,
                       r.fabric_tx_id, r.block_number, r.confirmed_at, r.verification_status, r.last_verified_at
                FROM blockchain_outbox o LEFT JOIN blockchain_records r ON r.outbox_id = o.id WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) { sql.append(" AND o.status = ?"); args.add(status); }
        if (eventType != null && !eventType.isBlank()) { sql.append(" AND o.event_type = ?"); args.add(eventType); }
        sql.append(" ORDER BY o.sequence_no DESC LIMIT ? OFFSET ?");
        args.add(Math.min(Math.max(size, 1), 200));
        args.add(Math.max(page, 0) * Math.min(Math.max(size, 1), 200));
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> event(UUID id) {
        OutboxEvent e = outbox.findById(id).orElseThrow(() -> com.fbn.common.ApiException.notFound("Event"));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("event", e);
        m.put("record", records.findByOutboxId(id).orElse(null));
        String canonical;
        try {
            canonical = BlockchainOutboxService.canonical(READER.readValue(e.getPayload(), TreeMap.class));
            m.put("payloadHashValid", Hashing.sha256(canonical).equals(e.getPayloadHash()));
        } catch (Exception ex) {
            m.put("payloadHashValid", false);
        }
        m.put("chainHashValid", BlockchainOutboxService.chainHash(e.getPreviousHash(), e.getPayloadHash(), e.getSequenceNo()).equals(e.getChainHash()));
        return m;
    }

    @Transactional(readOnly = true)
    public List<OutboxEvent> forAggregate(String type, UUID id) { return outbox.findByAggregateTypeAndAggregateIdOrderBySequenceNo(type, id); }

    /** Payload-only hash check for a document/record a user holds: returns matching events. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> findByHash(String sha256) {
        return jdbc.queryForList("""
                SELECT o.id, o.sequence_no, o.event_type, o.aggregate_type, o.aggregate_id, o.status, o.created_at
                FROM blockchain_outbox o WHERE o.payload_hash = ? OR o.chain_hash = ? OR o.payload->>'sha256' = ?
                ORDER BY o.sequence_no
                """, sha256, sha256, sha256);
    }

}
