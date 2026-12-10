package com.fbn.shareholder;

import com.fbn.shareholder.ShareEntities.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ShareRepositories {
    private ShareRepositories() {}

    public interface ShareClassRepository extends JpaRepository<ShareClass, UUID> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select c from ShareClass c where c.id = :id")
        Optional<ShareClass> findForUpdate(@Param("id") UUID id);
    }

    public interface ShareholderRepository extends JpaRepository<Shareholder, UUID> {
        Optional<Shareholder> findByUserId(UUID userId);
        List<Shareholder> findAllByOrderByShareholderCode();
    }

    public interface InvestmentRepository extends JpaRepository<Investment, UUID> {
        List<Investment> findByShareholderIdOrderByInvestmentDateDesc(UUID shareholderId);
        List<Investment> findAllByOrderByInvestmentDateDesc();
    }

    public interface ShareTransactionRepository extends JpaRepository<ShareTransaction, UUID> {
        List<ShareTransaction> findByShareholderIdOrderByCreatedAtDesc(UUID shareholderId);
        List<ShareTransaction> findAllByOrderByCreatedAtDesc();

        @Query("select coalesce(sum(t.numberOfShares), 0) from ShareTransaction t where t.shareClassId = :cls and t.transactionType = 'ALLOTMENT' and t.status in ('PENDING_APPROVAL','APPROVED','RECORDED')")
        long allottedOrPending(@Param("cls") UUID shareClassId);

        @Query("select coalesce(sum(t.numberOfShares), 0) from ShareTransaction t where t.shareClassId = :cls and t.transactionType = 'CANCELLATION' and t.status = 'RECORDED'")
        long cancelled(@Param("cls") UUID shareClassId);

        @Query("select coalesce(max(t.distinctiveTo), 0) from ShareTransaction t where t.shareClassId = :cls")
        long maxDistinctive(@Param("cls") UUID shareClassId);
    }

    public interface ShareholdingRepository extends JpaRepository<Shareholding, UUID> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select h from Shareholding h where h.shareholderId = :sh and h.shareClassId = :cls and h.status = 'CURRENT'")
        Optional<Shareholding> findCurrentForUpdate(@Param("sh") UUID shareholderId, @Param("cls") UUID shareClassId);

        @Query("""
                select h from Shareholding h where h.effectiveFrom <= :date and (h.effectiveTo is null or h.effectiveTo >= :date)
                  and h.numberOfShares > 0
                """)
        List<Shareholding> effectiveOn(@Param("date") LocalDate date);

        List<Shareholding> findByShareholderIdOrderByEffectiveFromDesc(UUID shareholderId);
        List<Shareholding> findAllByOrderByEffectiveFromDesc();
    }

    public interface ShareTransferRepository extends JpaRepository<ShareTransfer, UUID> {
        List<ShareTransfer> findAllByOrderByCreatedAtDesc();
    }

    public interface AgreementRepository extends JpaRepository<ShareholderAgreement, UUID> {
        List<ShareholderAgreement> findAllByOrderByEffectiveDateDesc();
        Optional<ShareholderAgreement> findTopByAgreementNameOrderByVersionNumberDesc(String name);
    }

    public interface ExitRequestRepository extends JpaRepository<ExitRequest, UUID> {
        List<ExitRequest> findAllByOrderByCreatedAtDesc();
        List<ExitRequest> findByShareholderIdOrderByCreatedAtDesc(UUID shareholderId);
    }
}
