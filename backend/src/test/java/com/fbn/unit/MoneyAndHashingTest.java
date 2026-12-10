package com.fbn.unit;

import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.common.Hashing;
import com.fbn.common.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class MoneyAndHashingTest {
    @Test
    void allocationIsProportionalAndExact() {
        List<BigDecimal> parts = Money.allocate(new BigDecimal("100000.00"), List.of(20000L, 30000L, 10000L, 40000L));
        assertThat(parts).extracting(BigDecimal::toPlainString).containsExactly("20000.00", "30000.00", "10000.00", "40000.00");
    }

    @Test
    void allocationDistributesRemainderPaisaWithoutLoss() {
        List<BigDecimal> parts = Money.allocate(new BigDecimal("100.00"), List.of(1L, 1L, 1L));
        assertThat(parts.stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100.00");
        assertThat(parts).allSatisfy(p -> assertThat(p).isBetween(new BigDecimal("33.33"), new BigDecimal("33.34")));
    }

    @Test
    void percentOfRoundsToPaise() {
        assertThat(Money.percentOf(new BigDecimal("1000.00"), new BigDecimal("25.17"))).isEqualByComparingTo("251.70");
    }

    @Test
    void chainHashMatchesTheChaincodeReferenceVector() {
        // identical vector is asserted in blockchain/chaincode/fbnaudit/fbnaudit_test.go
        String h = BlockchainOutboxService.chainHash(null, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", 1);
        assertThat(h).isEqualTo("68b046f19e1be7ecb5efec92a3543f35957ffae27195c18d097324eae1dc7305");
    }

    @Test
    void canonicalJsonSortsKeysAtEveryLevel() {
        Map<String, Object> m = new TreeMap<>(Map.of("b", 1, "a", Map.of("z", 1, "y", 2)));
        assertThat(BlockchainOutboxService.canonical(m)).isEqualTo("{\"a\":{\"y\":2,\"z\":1},\"b\":1}");
    }

    @Test
    void hmacIsHex() {
        assertThat(Hashing.hmacSha256Hex("secret", "body")).hasSize(64).matches("[0-9a-f]+");
    }
}
