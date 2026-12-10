package com.fbn.blockchain;

import java.util.Optional;

/** Used when fbn.blockchain.mode=disabled: nothing is ever reported as confirmed. */
public class DisabledLedgerNetwork implements LedgerNetwork {
    @Override public boolean enabled() { return false; }
    @Override public Confirmation submit(OutboxEvent e) { throw new IllegalStateException("Blockchain network is disabled"); }
    @Override public Optional<OnChain> read(long sequenceNo) { return Optional.empty(); }
}
