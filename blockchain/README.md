# Blockchain (Hyperledger Fabric)

The backend writes every important event (financial transactions, approval decisions, share allotments and
transfers, legal document hashes, monthly closings, dividend declarations, refunds) to a **transactional outbox** in
the same database transaction as the change itself. Each event is linked into a SHA-256 hash chain:

```
payloadHash = SHA-256(canonical JSON payload)        // keys sorted, no whitespace
chainHash   = SHA-256((previousHash or "GENESIS") + "|" + payloadHash + "|" + sequenceNo)
```

Only hashes and minimal non-sensitive metadata are stored on-chain. Names, contact details, bank details,
passwords and documents never leave the database.

## Modes

| `BLOCKCHAIN_MODE` | Behaviour |
|---|---|
| `disabled` (default) | Events stay `PENDING` in the outbox. The dashboard shows a clear **"Blockchain disabled"** banner; the local hash chain can still be verified. Nothing is ever reported as confirmed. |
| `fabric` | `BlockchainPublisher` submits events in sequence order and marks one `CONFIRMED` (and creates a `blockchain_records` row with the Fabric tx id and block number) only after the peer returns a **VALID** commit status. Failures retry with exponential backoff. |

## Chaincode `fbnaudit` (Go)

`chaincode/fbnaudit` — functions `RecordEvent`, `ReadEvent`, `GetHead`, `VerifyHash`. The chaincode recomputes the
chain hash and rejects any event that does not extend the current head; re-submitting the same event is idempotent.

Unit tests (no local Go needed):

```bash
docker run --rm -v "$PWD/chaincode/fbnaudit":/src -w /src golang:1.24-alpine go test ./...
```

## Running a local network (Apple Silicon OK)

```bash
./network/start-fabric.sh     # downloads fabric-samples on first run, creates channel fbnchannel, deploys fbnaudit
set -a; source network/fabric.env; set +a
cd ../backend && ./mvnw spring-boot:run
./network/stop-fabric.sh
```

Verification endpoints: `GET /api/blockchain/status`, `POST /api/blockchain/verify/local`,
`POST /api/blockchain/verify/network`, `GET /api/blockchain/events`.
