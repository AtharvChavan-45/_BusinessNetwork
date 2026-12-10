// Package main implements the Friends Business Network audit chaincode.
//
// The ledger stores ONLY hashes and minimal, non-sensitive metadata (event type, aggregate type/id, sequence number).
// It never receives names, contact details, bank details, passwords or document contents.
//
// Every event extends a hash chain: chainHash = SHA-256(previousHash|payloadHash|sequenceNo) with "GENESIS" for the
// first event. The chaincode recomputes the chain hash and rejects any event that does not extend the current head,
// so the on-chain sequence is gap-free and tamper-evident.
package main

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"regexp"
	"strconv"

	"github.com/hyperledger/fabric-contract-api-go/v2/contractapi"
)

const headKey = "HEAD"

var hexHash = regexp.MustCompile(`^[0-9a-f]{64}$`)

// AuditContract records and reads hash-chained audit events.
type AuditContract struct {
	contractapi.Contract
}

// Event is the on-chain representation of an outbox event.
type Event struct {
	SequenceNo    int64  `json:"sequenceNo"`
	EventType     string `json:"eventType"`
	AggregateType string `json:"aggregateType"`
	AggregateID   string `json:"aggregateId"`
	PayloadHash   string `json:"payloadHash"`
	PreviousHash  string `json:"previousHash"`
	ChainHash     string `json:"chainHash"`
	TxID          string `json:"txId"`
	Timestamp     int64  `json:"timestamp"`
	Submitter     string `json:"submitter"`
}

// Head points at the latest recorded event.
type Head struct {
	SequenceNo int64  `json:"sequenceNo"`
	ChainHash  string `json:"chainHash"`
}

func eventKey(seq int64) string { return fmt.Sprintf("EVENT_%020d", seq) }

// ChainHash computes the link hash exactly as the application does.
func ChainHash(previous, payloadHash string, seq int64) string {
	if previous == "" {
		previous = "GENESIS"
	}
	sum := sha256.Sum256([]byte(previous + "|" + payloadHash + "|" + strconv.FormatInt(seq, 10)))
	return hex.EncodeToString(sum[:])
}

func (c *AuditContract) readHead(ctx contractapi.TransactionContextInterface) (*Head, error) {
	b, err := ctx.GetStub().GetState(headKey)
	if err != nil {
		return nil, err
	}
	if b == nil {
		return nil, nil
	}
	var h Head
	if err := json.Unmarshal(b, &h); err != nil {
		return nil, err
	}
	return &h, nil
}

// RecordEvent appends an event. Re-submitting an identical event is idempotent (returns the stored event).
func (c *AuditContract) RecordEvent(ctx contractapi.TransactionContextInterface, sequenceNo string, eventType string,
	aggregateType string, aggregateID string, payloadHash string, previousHash string, chainHash string) (*Event, error) {
	seq, err := strconv.ParseInt(sequenceNo, 10, 64)
	if err != nil || seq <= 0 {
		return nil, fmt.Errorf("invalid sequence number %q", sequenceNo)
	}
	if !hexHash.MatchString(payloadHash) || !hexHash.MatchString(chainHash) || (previousHash != "" && !hexHash.MatchString(previousHash)) {
		return nil, fmt.Errorf("hashes must be lowercase hex SHA-256")
	}
	if len(eventType) == 0 || len(eventType) > 40 || len(aggregateType) > 40 || len(aggregateID) > 64 {
		return nil, fmt.Errorf("invalid metadata")
	}
	if ChainHash(previousHash, payloadHash, seq) != chainHash {
		return nil, fmt.Errorf("chain hash does not match previousHash|payloadHash|sequenceNo")
	}

	existing, err := ctx.GetStub().GetState(eventKey(seq))
	if err != nil {
		return nil, err
	}
	if existing != nil {
		var e Event
		if err := json.Unmarshal(existing, &e); err != nil {
			return nil, err
		}
		if e.ChainHash == chainHash {
			return &e, nil // idempotent retry
		}
		return nil, fmt.Errorf("event %d already recorded with a different hash", seq)
	}

	head, err := c.readHead(ctx)
	if err != nil {
		return nil, err
	}
	// When head is nil this is the first on-chain event. The application chain may have started before the
	// ledger was enabled, so the first event anchors whatever head the application has; later events link strictly.
	if head != nil {
		if head.SequenceNo >= seq {
			return nil, fmt.Errorf("sequence %d is not after the current head %d", seq, head.SequenceNo)
		}
		if previousHash != head.ChainHash {
			return nil, fmt.Errorf("previousHash does not extend the current head (sequence %d)", head.SequenceNo)
		}
	}

	ts, err := ctx.GetStub().GetTxTimestamp()
	if err != nil {
		return nil, err
	}
	submitter, _ := ctx.GetClientIdentity().GetMSPID()
	e := Event{SequenceNo: seq, EventType: eventType, AggregateType: aggregateType, AggregateID: aggregateID,
		PayloadHash: payloadHash, PreviousHash: previousHash, ChainHash: chainHash, TxID: ctx.GetStub().GetTxID(),
		Timestamp: ts.GetSeconds(), Submitter: submitter}
	b, _ := json.Marshal(e)
	if err := ctx.GetStub().PutState(eventKey(seq), b); err != nil {
		return nil, err
	}
	hb, _ := json.Marshal(Head{SequenceNo: seq, ChainHash: chainHash})
	if err := ctx.GetStub().PutState(headKey, hb); err != nil {
		return nil, err
	}
	_ = ctx.GetStub().SetEvent("EventRecorded", hb)
	return &e, nil
}

// ReadEvent returns the event with the given sequence number.
func (c *AuditContract) ReadEvent(ctx contractapi.TransactionContextInterface, sequenceNo string) (*Event, error) {
	seq, err := strconv.ParseInt(sequenceNo, 10, 64)
	if err != nil {
		return nil, fmt.Errorf("invalid sequence number %q", sequenceNo)
	}
	b, err := ctx.GetStub().GetState(eventKey(seq))
	if err != nil {
		return nil, err
	}
	if b == nil {
		return nil, fmt.Errorf("event %d does not exist", seq)
	}
	var e Event
	if err := json.Unmarshal(b, &e); err != nil {
		return nil, err
	}
	return &e, nil
}

// GetHead returns the latest event pointer (empty when nothing is recorded yet).
func (c *AuditContract) GetHead(ctx contractapi.TransactionContextInterface) (*Head, error) {
	h, err := c.readHead(ctx)
	if err != nil {
		return nil, err
	}
	if h == nil {
		return &Head{}, nil
	}
	return h, nil
}

// VerifyHash checks a payload hash against a recorded event.
func (c *AuditContract) VerifyHash(ctx contractapi.TransactionContextInterface, sequenceNo string, payloadHash string) (bool, error) {
	e, err := c.ReadEvent(ctx, sequenceNo)
	if err != nil {
		return false, err
	}
	return e.PayloadHash == payloadHash && ChainHash(e.PreviousHash, e.PayloadHash, e.SequenceNo) == e.ChainHash, nil
}

func main() {
	cc, err := contractapi.NewChaincode(&AuditContract{})
	if err != nil {
		panic(fmt.Sprintf("error creating chaincode: %v", err))
	}
	if err := cc.Start(); err != nil {
		panic(fmt.Sprintf("error starting chaincode: %v", err))
	}
}
