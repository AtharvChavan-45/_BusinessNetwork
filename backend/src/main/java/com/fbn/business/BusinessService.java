package com.fbn.business;

import com.fbn.approval.ApprovalDecidedEvent;
import com.fbn.approval.ApprovalEntities.Approval;
import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.business.BusinessEntities.*;
import com.fbn.business.BusinessRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.common.Money;
import com.fbn.config.FbnProperties;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.shareholder.ShareEntities.Shareholder;
import com.fbn.shareholder.ShareRepositories.ShareholderRepository;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import jakarta.validation.constraints.*;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Businesses come into existence only through an approved proposal: any active shareholder proposes, shareholders
 * discuss and vote, and an administrator then establishes the approved business.
 */
@Service
public class BusinessService {
    private final BusinessRepository businesses;
    private final ProposalRepository proposals;
    private final CategoryRepository categories;
    private final DiscussionRepository discussions;
    private final CommentRepository comments;
    private final ShareholderRepository shareholders;
    private final ApprovalService approvals;
    private final AuditService audit;
    private final NotificationService notifications;
    private final UserRepository users;
    private final FbnProperties props;

    public BusinessService(BusinessRepository businesses, ProposalRepository proposals, CategoryRepository categories,
                           DiscussionRepository discussions, CommentRepository comments, ShareholderRepository shareholders,
                           ApprovalService approvals, AuditService audit, NotificationService notifications, UserRepository users,
                           FbnProperties props) {
        this.businesses = businesses;
        this.proposals = proposals;
        this.categories = categories;
        this.discussions = discussions;
        this.comments = comments;
        this.shareholders = shareholders;
        this.approvals = approvals;
        this.audit = audit;
        this.notifications = notifications;
        this.users = users;
        this.props = props;
    }

    public record ProposalRequest(@NotBlank @Size(max = 150) String businessName, @NotBlank @Size(max = 100) String businessCategory,
                                  @NotBlank @Size(max = 5000) String description,
                                  @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 2) BigDecimal estimatedInvestment,
                                  @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 2) BigDecimal expectedRevenue,
                                  @NotNull @DecimalMin("0") @Digits(integer = 15, fraction = 2) BigDecimal expectedExpenses) {}

    public record EstablishRequest(@NotNull LocalDate startDate, @Size(max = 5000) String description) {}

    public record BusinessUpdate(@NotBlank @Size(max = 5000) String description, @NotBlank String status, @Size(max = 500) String imageUrl) {}

    @Transactional
    public BusinessProposal propose(ProposalRequest r) {
        AuthUser me = CurrentUser.get();
        Shareholder sh = shareholders.findByUserId(me.id()).filter(s -> "ACTIVE".equals(s.getStatus()))
                .orElseThrow(() -> ApiException.forbidden("Only active shareholders can propose a business"));
        if (businesses.existsByBusinessNameIgnoreCase(r.businessName().trim())) throw ApiException.conflict("A business with this name already exists");
        BusinessProposal p = new BusinessProposal();
        p.setProposedBy(sh.getId());
        p.setBusinessName(r.businessName().trim());
        p.setBusinessCategory(r.businessCategory().trim());
        p.setDescription(r.description());
        p.setEstimatedInvestment(Money.round(r.estimatedInvestment()));
        p.setExpectedRevenue(Money.round(r.expectedRevenue()));
        p.setExpectedExpenses(Money.round(r.expectedExpenses()));
        p.setStatus("VOTING");
        proposals.save(p);
        ensureCategory(p.getBusinessCategory());
        BigDecimal profit = p.getExpectedRevenue().subtract(p.getExpectedExpenses());
        Approval a = approvals.open(ApprovalType.BUSINESS_PROPOSAL, p.getId(), "New business: " + p.getBusinessName(),
                p.getDescription() + "\n\nEstimated investment ₹" + p.getEstimatedInvestment() + "; expected monthly revenue ₹"
                        + p.getExpectedRevenue() + "; expected monthly expenses ₹" + p.getExpectedExpenses()
                        + "; expected monthly operating profit ₹" + profit + ".", p.getEstimatedInvestment());
        p.setApprovalId(a.getId());
        BusinessDiscussion d = new BusinessDiscussion();
        d.setProposalId(p.getId());
        d.setTitle("Discussion: " + p.getBusinessName());
        d.setCreatedBy(me.id());
        discussions.save(d);
        audit.log("PROPOSAL_CREATED", "BusinessProposal", p.getId(), Map.of("name", p.getBusinessName(), "investment", p.getEstimatedInvestment()));
        return p;
    }

    @Transactional
    public BusinessProposal withdraw(UUID proposalId) {
        BusinessProposal p = proposals.findById(proposalId).orElseThrow(() -> ApiException.notFound("Proposal"));
        approvals.cancel(p.getApprovalId(), "Proposal withdrawn by proposer");
        return proposals.findById(proposalId).orElseThrow();
    }

    @EventListener
    public void onDecision(ApprovalDecidedEvent e) {
        if (e.type() != ApprovalType.BUSINESS_PROPOSAL) return;
        proposals.findById(e.referenceId()).filter(p -> "VOTING".equals(p.getStatus())).ifPresent(p -> {
            p.setStatus(switch (e.outcome()) {
                case "APPROVED" -> "APPROVED";
                case "EXPIRED" -> "EXPIRED";
                case "CANCELLED" -> "WITHDRAWN";
                default -> "REJECTED";
            });
            proposals.save(p);
            if (e.approved()) {
                notifications.notifyRoles(List.of(RoleName.ADMIN, RoleName.SUPER_ADMIN), NotificationType.BUSINESS_APPROVED,
                        "Business approved: " + p.getBusinessName(), "Shareholders approved the proposal. It can now be established.",
                        "/admin/businesses");
            } else if (!"CANCELLED".equals(e.outcome())) {
                shareholders.findById(p.getProposedBy()).ifPresent(s -> notifications.notify(s.getUserId(), NotificationType.BUSINESS_REJECTED,
                        "Proposal " + e.outcome().toLowerCase() + ": " + p.getBusinessName(), "The proposal did not reach the required approval.",
                        "/shareholder/proposals/" + p.getId()));
            }
        });
    }

    @Transactional
    public Business establish(UUID proposalId, EstablishRequest r) {
        BusinessProposal p = proposals.findById(proposalId).orElseThrow(() -> ApiException.notFound("Proposal"));
        if (!"APPROVED".equals(p.getStatus())) throw ApiException.rule("Only shareholder-approved proposals can be established");
        if (businesses.existsByBusinessNameIgnoreCase(p.getBusinessName())) throw ApiException.conflict("A business with this name already exists");
        Business b = new Business();
        b.setCompanyId(props.companyId());
        b.setBusinessName(p.getBusinessName());
        b.setBusinessCategory(p.getBusinessCategory());
        b.setDescription(r.description() == null || r.description().isBlank() ? p.getDescription() : r.description());
        b.setStartDate(r.startDate());
        b.setInitialBudget(p.getEstimatedInvestment());
        b.setProposalId(p.getId());
        b.setStatus("ACTIVE");
        businesses.save(b);
        p.setApprovedBusinessId(b.getId());
        p.setStatus("ESTABLISHED");
        audit.log("BUSINESS_ESTABLISHED", "Business", b.getId(), Map.of("name", b.getBusinessName(), "proposalId", p.getId()));
        return b;
    }

    @Transactional
    public Business update(UUID id, BusinessUpdate r) {
        Business b = businesses.findById(id).orElseThrow(() -> ApiException.notFound("Business"));
        if (!Set.of("SETUP", "ACTIVE", "SUSPENDED", "CLOSED").contains(r.status())) throw ApiException.badRequest("Invalid status");
        Map<String, Object> before = Map.of("description", String.valueOf(b.getDescription()), "status", b.getStatus());
        b.setDescription(r.description());
        b.setStatus(r.status());
        b.setImageUrl(r.imageUrl());
        audit.log("BUSINESS_UPDATED", "Business", id, before, Map.of("description", r.description(), "status", r.status()));
        return b;
    }

    @Transactional
    public BusinessComment comment(UUID proposalId, String text) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.SHAREHOLDER, RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT)) throw ApiException.forbidden("Not permitted");
        if (text == null || text.isBlank() || text.length() > 5000) throw ApiException.badRequest("Comment must be 1-5000 characters");
        BusinessDiscussion d = discussions.findByProposalIdOrderByCreatedAt(proposalId).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("Discussion"));
        BusinessComment c = new BusinessComment();
        c.setDiscussionId(d.getId());
        c.setUserId(me.id());
        c.setComment(text.trim());
        return comments.save(c);
    }

    @Transactional
    public BusinessCategory addCategory(String name, String description) {
        if (name == null || name.isBlank()) throw ApiException.badRequest("Category name is required");
        if (categories.findByNameIgnoreCase(name.trim()).isPresent()) throw ApiException.conflict("Category already exists");
        BusinessCategory c = new BusinessCategory();
        c.setName(name.trim());
        c.setDescription(description);
        categories.save(c);
        audit.log("CATEGORY_ADDED", "BusinessCategory", c.getId(), Map.of("name", c.getName()));
        return c;
    }

    private void ensureCategory(String name) {
        if (categories.findByNameIgnoreCase(name).isEmpty()) {
            BusinessCategory c = new BusinessCategory();
            c.setName(name);
            categories.save(c);
        }
    }

    public String userName(UUID userId) {
        return users.findById(userId).map(u -> u.getFullName()).orElse("—");
    }
}
