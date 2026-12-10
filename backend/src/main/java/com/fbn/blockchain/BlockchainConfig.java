package com.fbn.blockchain;

import com.fbn.config.FbnProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BlockchainConfig {
    @Bean
    public LedgerNetwork ledgerNetwork(FbnProperties props) {
        return props.blockchain().enabled() ? new FabricLedgerNetwork(props.blockchain()) : new DisabledLedgerNetwork();
    }
}
