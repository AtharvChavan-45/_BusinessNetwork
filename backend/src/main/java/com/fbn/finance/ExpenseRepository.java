package com.fbn.finance;

import com.fbn.finance.ExpenseEntities.Expense;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Expense e where e.id = :id")
    Optional<Expense> findForUpdate(@Param("id") UUID id);

    @Query("""
            select e from Expense e where (:status is null or e.status = :status)
              and (:businessId is null or e.businessId = :businessId)
              and (:category is null or e.expenseCategory = :category)
            """)
    Page<Expense> search(@Param("status") String status, @Param("businessId") UUID businessId, @Param("category") String category, Pageable pageable);

    interface ExpenseApprovalRepository extends JpaRepository<ExpenseEntities.ExpenseApproval, UUID> {
        Optional<ExpenseEntities.ExpenseApproval> findByExpenseId(UUID expenseId);
    }
}
