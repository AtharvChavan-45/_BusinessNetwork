package com.fbn.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {
    Optional<Customer> findByUserId(UUID userId);

    @Query("""
            select c from Customer c where :q is null or lower(c.fullName) like lower(concat('%', cast(:q as string), '%'))
              or c.phone like concat('%', cast(:q as string), '%') or lower(c.customerCode) like lower(concat('%', cast(:q as string), '%'))
            """)
    Page<Customer> search(@Param("q") String q, Pageable pageable);
}
