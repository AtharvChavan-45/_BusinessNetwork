package com.fbn.finance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChartAccountRepository extends JpaRepository<ChartAccount, UUID> {
    Optional<ChartAccount> findByAccountCode(String code);
    List<ChartAccount> findAllByOrderByAccountCode();
}
