package main

import "testing"

func TestChainHashMatchesApplication(t *testing.T) {
	// Same formula as BlockchainOutboxService.chainHash in the Java backend.
	got := ChainHash("", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 1)
	if got != "68b046f19e1be7ecb5efec92a3543f35957ffae27195c18d097324eae1dc7305" {
		t.Fatalf("chain hash %s does not match the reference vector", got)
	}
	if got != ChainHash("", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 1) {
		t.Fatal("hash must be deterministic")
	}
	if got == ChainHash("", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 2) {
		t.Fatal("sequence must be part of the hash")
	}
}

func TestEventKeyOrdering(t *testing.T) {
	if !(eventKey(9) < eventKey(10)) {
		t.Fatal("event keys must sort numerically")
	}
}
