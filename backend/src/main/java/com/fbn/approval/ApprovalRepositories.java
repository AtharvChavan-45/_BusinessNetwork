package com.fbn.approval;

import com.fbn.approval.ApprovalEntities.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class ApprovalRepositories {
    private ApprovalRepositories() {}

    public interface PolicyRepository extends JpaRepository<ApprovalPolicy, UUID> {
        Optional<ApprovalPolicy> findByDecisionType(String type);
        List<ApprovalPolicy> findAllByOrderByDecisionType();
    }

    public interface ApprovalRepository extends JpaRepository<Approval, UUID> {
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select a from Approval a where a.id = :id")
        Optional<Approval> findForUpdate(@Param("id") UUID id);

        @Query("""
                select a from Approval a where (:status is null or a.status = :status)
                  and (:type is null or a.approvalType = :type)
                """)
        Page<Approval> search(@Param("status") String status, @Param("type") ApprovalType type, Pageable pageable);

        @Query("select a.id from Approval a where a.status = 'PENDING' and a.deadline < :now")
        List<UUID> findOverdue(@Param("now") Instant now);

        @Query("""
                select a from Approval a where a.status = 'PENDING'
                  and exists (select 1 from EligibleVoter v where v.approvalId = a.id and v.shareholderId = :sh)
                  and not exists (select 1 from Vote x where x.approvalId = a.id and x.shareholderId = :sh)
                order by a.deadline
                """)
        List<Approval> pendingFor(@Param("sh") UUID shareholderId);
    }

    public interface EligibleVoterRepository extends JpaRepository<EligibleVoter, UUID> {
        List<EligibleVoter> findByApprovalId(UUID approvalId);
        Optional<EligibleVoter> findByApprovalIdAndShareholderId(UUID approvalId, UUID shareholderId);
    }

    public interface VoteRepository extends JpaRepository<Vote, UUID> {
        List<Vote> findByApprovalIdOrderByVotedAt(UUID approvalId);
        boolean existsByApprovalIdAndShareholderId(UUID approvalId, UUID shareholderId);
        Page<Vote> findByShareholderId(UUID shareholderId, Pageable pageable);
    }

    public interface HistoryRepository extends JpaRepository<ApprovalHistory, UUID> {
        List<ApprovalHistory> findByApprovalIdOrderByCreatedAt(UUID approvalId);
    }
}
