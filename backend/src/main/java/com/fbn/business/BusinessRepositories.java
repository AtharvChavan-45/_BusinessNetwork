package com.fbn.business;

import com.fbn.business.BusinessEntities.*;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class BusinessRepositories {
    private BusinessRepositories() {}

    public interface BusinessRepository extends JpaRepository<Business, UUID> {
        List<Business> findAllByOrderByBusinessName();
        List<Business> findByStatusOrderByBusinessName(String status);
        boolean existsByBusinessNameIgnoreCase(String name);
    }

    public interface ProposalRepository extends JpaRepository<BusinessProposal, UUID> {
        List<BusinessProposal> findAllByOrderByCreatedAtDesc();
        List<BusinessProposal> findByStatusOrderByCreatedAtDesc(String status);
    }

    public interface CategoryRepository extends JpaRepository<BusinessCategory, UUID> {
        List<BusinessCategory> findAllByOrderByName();
        Optional<BusinessCategory> findByNameIgnoreCase(String name);
    }

    public interface DiscussionRepository extends JpaRepository<BusinessDiscussion, UUID> {
        List<BusinessDiscussion> findByProposalIdOrderByCreatedAt(UUID proposalId);
    }

    public interface CommentRepository extends JpaRepository<BusinessComment, UUID> {
        List<BusinessComment> findByDiscussionIdOrderByCreatedAt(UUID discussionId);
        long countByDiscussionId(UUID discussionId);
    }
}
