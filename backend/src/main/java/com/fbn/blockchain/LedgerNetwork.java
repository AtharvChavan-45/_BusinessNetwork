package com.fbn.blockchain;

import java.util.Optional;

/** Abstraction over the permissioned ledger so the app runs (clearly flagged) when the network is disabled. */
public interface LedgerNetwork {
    record Confirmation(String txId, long blockNumber) {}
    record OnChain(long sequenceNo, String chainHash, String payloadHash, String previousHash, String txId) {}

    boolean enabled();

    /** Submits and WAITS for the commit status. Returns only when the network has committed the transaction as valid. */
    Confirmation submit(OutboxEvent e) throws Exception;

    Optional<OnChain> read(long sequenceNo) throws Exception;
}
