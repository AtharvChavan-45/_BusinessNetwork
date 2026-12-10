package com.fbn.finance;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class FinanceRepositories {
    private FinanceRepositories() {}

    public interface TransactionRepository extends JpaRepository<FinancialTransaction, UUID>, JpaSpecificationExecutor<FinancialTransaction> {
        Optional<FinancialTransaction> findByReversalOfId(UUID id);
        Optional<FinancialTransaction> findByTransactionNumber(String number);
    }

    public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {
        Optional<JournalEntry> findByReversalOfEntryId(UUID id);
        List<JournalEntry> findByTransactionId(UUID transactionId);
        List<JournalEntry> findBySourceTypeAndSourceId(String sourceType, UUID sourceId);

        @Query("""
                select j from JournalEntry j where (cast(:from as date) is null or j.entryDate >= :from)
                  and (cast(:to as date) is null or j.entryDate <= :to)
                  and (:q is null or lower(j.description) like lower(concat('%', cast(:q as string), '%')) or j.entryNumber like concat('%', cast(:q as string), '%'))
                """)
        Page<JournalEntry> search(@Param("from") java.time.LocalDate from, @Param("to") java.time.LocalDate to,
                                  @Param("q") String q, Pageable pageable);
    }

    public interface JournalLineRepository extends JpaRepository<JournalEntryLine, UUID> {
        List<JournalEntryLine> findByJournalEntryId(UUID journalEntryId);
        List<JournalEntryLine> findByJournalEntryIdIn(List<UUID> ids);
    }
}
