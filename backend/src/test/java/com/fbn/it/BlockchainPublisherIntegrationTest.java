package com.fbn.it;

import com.fbn.blockchain.BlockchainPublisher;
import com.fbn.blockchain.BlockchainVerificationService;
import com.fbn.blockchain.LedgerNetwork;
import com.fbn.blockchain.OutboxEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Publisher behaviour with an in-memory stand-in for the Fabric network: events become CONFIRMED only after the
 * network confirms, strictly in sequence; a failure leaves events unconfirmed and stops publishing.
 */
class BlockchainPublisherIntegrationTest extends IntegrationTestBase {
    static final FakeNetwork NETWORK = new FakeNetwork();

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        LedgerNetwork fakeLedgerNetwork() { return NETWORK; }
    }

    static class FakeNetwork implements LedgerNetwork {
        final Map<Long, OnChain> ledger = new ConcurrentHashMap<>();
        final AtomicBoolean down = new AtomicBoolean();
        @Override public boolean enabled() { return true; }
        @Override public Confirmation submit(OutboxEvent e) {
            if (down.get()) throw new IllegalStateException("peer unreachable");
            String prevOnChain = ledger.containsKey(e.getSequenceNo() - 1) ? ledger.get(e.getSequenceNo() - 1).chainHash() : null;
            if (!ledger.isEmpty() && !java.util.Objects.equals(prevOnChain, e.getPreviousHash())) throw new IllegalStateException("out of order");
            ledger.put(e.getSequenceNo(), new OnChain(e.getSequenceNo(), e.getChainHash(), e.getPayloadHash(), e.getPreviousHash(), "tx" + e.getSequenceNo()));
            return new Confirmation("tx" + e.getSequenceNo(), 100 + e.getSequenceNo());
        }
        @Override public Optional<OnChain> read(long seq) { return Optional.ofNullable(ledger.get(seq)); }
    }

    @Autowired BlockchainPublisher publisher;
    @Autowired BlockchainVerificationService verification;

    @Test
    void confirmsOnlyWhatTheNetworkConfirmedAndVerifiesAgainstTheLedger() {
        NETWORK.down.set(true);
        publisher.publish();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_records", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status = 'CONFIRMED'", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status = 'FAILED'", Long.class)).isEqualTo(1);

        NETWORK.down.set(false);
        jdbc.update("UPDATE blockchain_outbox SET next_attempt_at = now() WHERE status = 'FAILED'");
        long total = jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox", Long.class);
        for (int i = 0; i < 10 && jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status <> 'CONFIRMED'", Long.class) > 0; i++) publisher.publish();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_outbox WHERE status = 'CONFIRMED'", Long.class)).isEqualTo(total);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM blockchain_records", Long.class)).isEqualTo(total);

        var result = verification.verifyNetwork();
        assertThat(result.available()).isTrue();
        assertThat(result.verified()).isEqualTo((int) total);
        assertThat(result.mismatched() + result.missing()).isZero();
        assertThat(verification.verifyLocal().intact()).isTrue();
    }
}
