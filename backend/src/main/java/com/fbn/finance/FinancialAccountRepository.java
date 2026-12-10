package com.fbn.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, UUID> {
    Optional<FinancialAccount> findFirstByAccountTypeAndStatusOrderByAccountName(String type, String status);
}
