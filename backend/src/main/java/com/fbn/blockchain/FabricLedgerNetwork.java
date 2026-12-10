package com.fbn.blockchain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fbn.config.FbnProperties;
import io.grpc.Grpc;
import io.grpc.ManagedChannel;
import io.grpc.TlsChannelCredentials;
import org.hyperledger.fabric.client.*;
import org.hyperledger.fabric.client.identity.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Hyperledger Fabric Gateway client. Connects lazily (the application must start even when the network is down)
 * and treats an event as confirmed ONLY when the commit status from the peer is VALID.
 */
public class FabricLedgerNetwork implements LedgerNetwork, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(FabricLedgerNetwork.class);
    private final FbnProperties.Blockchain cfg;
    private final ObjectMapper mapper = new ObjectMapper();
    private ManagedChannel channel;
    private Gateway gateway;
    private Contract contract;

    public FabricLedgerNetwork(FbnProperties.Blockchain cfg) { this.cfg = cfg; }

    @Override public boolean enabled() { return true; }

    private synchronized Contract contract() throws Exception {
        if (contract != null) return contract;
        if (blank(cfg.tlsCertPath()) || blank(cfg.certPath()) || blank(cfg.keyDir()))
            throw new IllegalStateException("Fabric mode requires FABRIC_TLS_CERT_PATH, FABRIC_CERT_PATH and FABRIC_KEY_DIR");
        var creds = TlsChannelCredentials.newBuilder().trustManager(Path.of(cfg.tlsCertPath()).toFile()).build();
        channel = Grpc.newChannelBuilder(cfg.peerEndpoint(), creds).overrideAuthority(cfg.peerHostAlias()).build();
        Identity identity;
        try (Reader r = Files.newBufferedReader(Path.of(cfg.certPath()))) {
            identity = new X509Identity(cfg.mspId(), Identities.readX509Certificate(r));
        }
        Path keyFile;
        try (var files = Files.list(Path.of(cfg.keyDir()))) {
            keyFile = files.filter(Files::isRegularFile).findFirst().orElseThrow(() -> new IllegalStateException("No private key in " + cfg.keyDir()));
        }
        Signer signer;
        try (Reader r = Files.newBufferedReader(keyFile)) {
            signer = Signers.newPrivateKeySigner(Identities.readPrivateKey(r));
        }
        gateway = Gateway.newInstance().identity(identity).signer(signer).hash(Hash.SHA256).connection(channel)
                .evaluateOptions(o -> o.withDeadlineAfter(10, TimeUnit.SECONDS))
                .endorseOptions(o -> o.withDeadlineAfter(30, TimeUnit.SECONDS))
                .submitOptions(o -> o.withDeadlineAfter(10, TimeUnit.SECONDS))
                .commitStatusOptions(o -> o.withDeadlineAfter(1, TimeUnit.MINUTES))
                .connect();
        contract = gateway.getNetwork(cfg.channel()).getContract(cfg.chaincode());
        log.info("Connected to Fabric {} channel={} chaincode={}", cfg.peerEndpoint(), cfg.channel(), cfg.chaincode());
        return contract;
    }

    @Override
    public Confirmation submit(OutboxEvent e) throws Exception {
        Contract c = contract();
        // Only hashes and minimal non-sensitive metadata are sent to the ledger.
        var commit = c.newProposal("RecordEvent")
                .addArguments(Long.toString(e.getSequenceNo()), e.getEventType(), e.getAggregateType(), e.getAggregateId().toString(),
                        e.getPayloadHash(), e.getPreviousHash() == null ? "" : e.getPreviousHash(), e.getChainHash())
                .build().endorse().submitAsync();
        Status status = commit.getStatus();
        if (!status.isSuccessful())
            throw new IllegalStateException("Transaction " + status.getTransactionId() + " failed to commit: " + status.getCode());
        return new Confirmation(status.getTransactionId(), status.getBlockNumber());
    }

    @Override
    public Optional<OnChain> read(long sequenceNo) throws Exception {
        byte[] out;
        try {
            out = contract().evaluateTransaction("ReadEvent", Long.toString(sequenceNo));
        } catch (GatewayException ge) {
            if (String.valueOf(ge.getMessage()).contains("does not exist")) return Optional.empty();
            throw ge;
        }
        JsonNode n = mapper.readTree(new String(out, StandardCharsets.UTF_8));
        return Optional.of(new OnChain(n.path("sequenceNo").asLong(), n.path("chainHash").asText(), n.path("payloadHash").asText(),
                n.path("previousHash").asText(""), n.path("txId").asText()));
    }

    @Override
    public synchronized void close() {
        if (gateway != null) gateway.close();
        if (channel != null) channel.shutdownNow();
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
