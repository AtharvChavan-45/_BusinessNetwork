package com.fbn.blockchain;

import com.fbn.common.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** Exists only for events CONFIRMED by the Fabric network (committed in a block). */
@Entity
@Table(name = "blockchain_records")
@Getter
@Setter
public class BlockchainRecord extends BaseEntity {
    private UUID outboxId;
    private String eventType;
    private UUID transactionId;
    private UUID approvalId;
    private String referenceType;
    private UUID referenceId;
    private String blockchainNetwork;
    private String channelName;
    private String chaincodeName;
    private String transactionHash;
    private String previousHash;
    private String fabricTxId;
    private Long blockNumber;
    private Instant recordedAt;
    private Instant confirmedAt;
    private String verificationStatus;
    private Instant lastVerifiedAt;
}
