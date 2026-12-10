package com.fbn.blockchain;

import com.fbn.blockchain.BlockchainRepositories.OutboxRepository;
import com.fbn.blockchain.BlockchainRepositories.RecordRepository;
import com.fbn.config.FbnProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * Publishes outbox events to Fabric strictly in sequence order (the chaincode enforces the hash chain, so order
 * matters). A row becomes CONFIRMED and gets a blockchain_records entry only after the peer reports the commit as
 * VALID. Failures back off exponentially; publishing stops at the first failure to keep the chain ordered.
 * In disabled mode nothing is published and events remain PENDING (shown as "not on chain" in the dashboard).
 */
@Component
public class BlockchainPublisher {
    private static final Logger log = LoggerFactory.getLogger(BlockchainPublisher.class);
    private static final Set<String> APPROVAL_LINKED = Set.of("Approval");
    private final OutboxRepository outbox;
    private final RecordRepository records;
    private final LedgerNetwork network;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;
    private final FbnProperties props;

    public BlockchainPublisher(OutboxRepository outbox, RecordRepository records, LedgerNetwork network, TransactionTemplate tx,
                               JdbcTemplate jdbc, FbnProperties props) {
        this.outbox = outbox;
        this.records = records;
        this.network = network;
        this.tx = tx;
        this.jdbc = jdbc;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${fbn.blockchain.publish-interval-ms:10000}", initialDelay = 15000)
    public void publish() {
        if (!network.enabled()) return;
        for (int i = 0; i < 50; i++) {
            Boolean progressed = tx.execute(s -> publishNext());
            if (!Boolean.TRUE.equals(progressed)) return;
        }
    }

    /** Returns true when an event was confirmed and there may be more. */
    Boolean publishNext() {
        Boolean lock = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtext('fbn_blockchain_publisher'))", Boolean.class);
        if (!Boolean.TRUE.equals(lock)) return false;
        var due = outbox.findDue(Instant.now(), PageRequest.of(0, 1));
        if (due.isEmpty()) return false;
        OutboxEvent e = due.get(0);
        // never skip ahead of an earlier unconfirmed event
        Long earlier = jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE sequence_no < ? AND status <> 'CONFIRMED'", Long.class, e.getSequenceNo());
        if (earlier != null && earlier > 0) return false;
        e.setAttempts(e.getAttempts() + 1);
        e.setStatus("SUBMITTED");
        try {
            LedgerNetwork.Confirmation c = network.submit(e);
            BlockchainRecord r = new BlockchainRecord();
            r.setOutboxId(e.getId());
            r.setEventType(e.getEventType());
            if (APPROVAL_LINKED.contains(e.getAggregateType())) r.setApprovalId(e.getAggregateId());
            if ("Transaction".equals(e.getAggregateType())) r.setTransactionId(e.getAggregateId());
            r.setReferenceType(e.getAggregateType());
            r.setReferenceId(e.getAggregateId());
            r.setBlockchainNetwork(props.blockchain().networkName());
            r.setChannelName(props.blockchain().channel());
            r.setChaincodeName(props.blockchain().chaincode());
            r.setTransactionHash(e.getChainHash());
            r.setPreviousHash(e.getPreviousHash());
            r.setFabricTxId(c.txId());
            r.setBlockNumber(c.blockNumber());
            r.setRecordedAt(e.getCreatedAt());
            r.setConfirmedAt(Instant.now());
            r.setVerificationStatus("CONFIRMED");
            records.save(r);
            e.setStatus("CONFIRMED");
            e.setProcessedAt(Instant.now());
            e.setLastError(null);
            return true;
        } catch (Exception ex) {
            long backoff = Math.min(3600, (long) Math.pow(2, Math.min(e.getAttempts(), 12)) * 5);
            e.setStatus("FAILED");
            e.setLastError(truncate(ex.getMessage()));
            e.setNextAttemptAt(Instant.now().plus(Duration.ofSeconds(backoff)));
            log.warn("Blockchain publish of event #{} failed (attempt {}): {}", e.getSequenceNo(), e.getAttempts(), ex.getMessage());
            return false;
        }
    }

    private static String truncate(String s) { return s == null ? "unknown error" : s.length() > 1000 ? s.substring(0, 1000) : s; }
}
