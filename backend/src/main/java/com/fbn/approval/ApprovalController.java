package com.fbn.approval;

import com.fbn.approval.ApprovalEntities.*;
import com.fbn.approval.ApprovalRepositories.*;
import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.shareholder.ShareRepositories.ShareholderRepository;
import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import jakarta.validation.constraints.NotNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {
    private final ApprovalService service;
    private final ApprovalRepository approvals;
    private final EligibleVoterRepository voters;
    private final VoteRepository votes;
    private final HistoryRepository history;
    private final PolicyRepository policies;
    private final ShareholderRepository shareholders;
    private final UserRepository users;

    public ApprovalController(ApprovalService service, ApprovalRepository approvals, EligibleVoterRepository voters,
                              VoteRepository votes, HistoryRepository history, PolicyRepository policies,
                              ShareholderRepository shareholders, UserRepository users) {
        this.service = service;
        this.approvals = approvals;
        this.voters = voters;
        this.votes = votes;
        this.history = history;
        this.policies = policies;
        this.shareholders = shareholders;
        this.users = users;
    }

    public record ApprovalSummary(UUID id, String type, UUID referenceId, String title, String description, BigDecimal amount,
                                  BigDecimal requiredPercentage, BigDecimal approvalPercentage, BigDecimal rejectionPercentage,
                                  String status, Instant recordDate, Instant deadline, Instant createdAt, Instant completedAt,
                                  String requestedByName, String statutoryNote, Boolean myVotePending) {}

    public record VoterView(UUID shareholderId, String shareholderCode, String name, long votingShares, BigDecimal votingPower,
                            String choice, String comment, Instant votedAt) {}

    public record HistoryView(String action, String fromStatus, String toStatus, String details, String actor, Instant createdAt) {}

    public record ApprovalDetail(ApprovalSummary approval, List<VoterView> voters, List<HistoryView> history, String myChoice, boolean canVote) {}

    private boolean canView(AuthUser me) {
        return me.hasAny(RoleName.SHAREHOLDER, RoleName.ADMIN, RoleName.SUPER_ADMIN, RoleName.ACCOUNTANT);
    }

    private ApprovalSummary summary(Approval a, UUID myShareholderId) {
        Boolean pending = null;
        if (myShareholderId != null && "PENDING".equals(a.getStatus())) {
            pending = voters.findByApprovalIdAndShareholderId(a.getId(), myShareholderId).isPresent()
                    && !votes.existsByApprovalIdAndShareholderId(a.getId(), myShareholderId);
        }
        String requester = users.findById(a.getRequestedBy()).map(u -> u.getFullName()).orElse("—");
        return new ApprovalSummary(a.getId(), a.getApprovalType().name(), a.getReferenceId(), a.getTitle(), a.getDescription(),
                a.getAmount(), a.getRequiredPercentage(), a.getCurrentApprovalPercentage(), a.getCurrentRejectionPercentage(),
                a.getStatus(), a.getRecordDate(), a.getDeadline(), a.getCreatedAt(), a.getCompletedAt(), requester,
                a.getStatutoryNote(), pending);
    }

    private UUID myShareholderId(AuthUser me) {
        return shareholders.findByUserId(me.id()).map(s -> s.getId()).orElse(null);
    }

    @GetMapping
    public PageResponse<ApprovalSummary> list(@RequestParam(required = false) String status,
                                              @RequestParam(required = false) ApprovalType type,
                                              @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        AuthUser me = CurrentUser.get();
        if (!canView(me)) throw ApiException.forbidden("Not permitted");
        UUID shId = myShareholderId(me);
        var p = Pages.of(page, size, null, Set.of("createdAt", "deadline"), "createdAt");
        return PageResponse.of(approvals.search(status, type, p), a -> summary(a, shId));
    }

    @GetMapping("/pending-for-me")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public List<ApprovalSummary> pendingForMe() {
        UUID shId = myShareholderId(CurrentUser.get());
        if (shId == null) return List.of();
        return approvals.pendingFor(shId).stream().map(a -> summary(a, shId)).toList();
    }

    @GetMapping("/{id}")
    public ApprovalDetail get(@PathVariable UUID id) {
        AuthUser me = CurrentUser.get();
        if (!canView(me)) throw ApiException.forbidden("Not permitted");
        Approval a = approvals.findById(id).orElseThrow(() -> ApiException.notFound("Approval"));
        UUID shId = myShareholderId(me);
        Map<UUID, Vote> byHolder = new HashMap<>();
        votes.findByApprovalIdOrderByVotedAt(id).forEach(v -> byHolder.put(v.getShareholderId(), v));
        List<VoterView> vv = voters.findByApprovalId(id).stream().map(v -> {
            var sh = shareholders.findById(v.getShareholderId()).orElseThrow();
            String name = users.findById(sh.getUserId()).map(u -> u.getFullName()).orElse(sh.getShareholderCode());
            Vote vote = byHolder.get(v.getShareholderId());
            return new VoterView(v.getShareholderId(), sh.getShareholderCode(), name, v.getVotingShares(), v.getVotingPower(),
                    vote == null ? null : vote.getVoteChoice(), vote == null ? null : vote.getComment(), vote == null ? null : vote.getVotedAt());
        }).sorted(Comparator.comparing(VoterView::shareholderCode)).toList();
        List<HistoryView> hv = history.findByApprovalIdOrderByCreatedAt(id).stream().map(h -> new HistoryView(h.getAction(),
                h.getFromStatus(), h.getToStatus(), h.getDetails(),
                users.findById(h.getActorUserId()).map(u -> u.getFullName()).orElse("System"), h.getCreatedAt())).toList();
        String myChoice = shId == null ? null : Optional.ofNullable(byHolder.get(shId)).map(Vote::getVoteChoice).orElse(null);
        boolean canVote = shId != null && "PENDING".equals(a.getStatus()) && myChoice == null
                && voters.findByApprovalIdAndShareholderId(id, shId).isPresent() && Instant.now().isBefore(a.getDeadline());
        return new ApprovalDetail(summary(a, shId), vv, hv, myChoice, canVote);
    }

    @PostMapping("/{id}/votes")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public ApprovalDetail vote(@PathVariable UUID id, @RequestBody ApprovalService.VoteRequest r) {
        service.vote(id, r);
        return get(id);
    }

    public record CancelRequest(String reason) {}

    @PostMapping("/{id}/cancel")
    public ApprovalDetail cancel(@PathVariable UUID id, @RequestBody(required = false) CancelRequest r) {
        service.cancel(id, r == null ? null : r.reason());
        return get(id);
    }

    @GetMapping("/my-votes")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public PageResponse<Map<String, Object>> myVotes(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        UUID shId = myShareholderId(CurrentUser.get());
        if (shId == null) return new PageResponse<>(List.of(), 0, size, 0, 0);
        return PageResponse.of(votes.findByShareholderId(shId, Pages.of(page, size, null, Set.of("votedAt"), "votedAt")), v -> {
            Approval a = approvals.findById(v.getApprovalId()).orElseThrow();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("approvalId", a.getId());
            m.put("title", a.getTitle());
            m.put("type", a.getApprovalType());
            m.put("choice", v.getVoteChoice());
            m.put("votingPower", v.getVotingPower());
            m.put("votedAt", v.getVotedAt());
            m.put("outcome", a.getStatus());
            return m;
        });
    }

    public record PolicyView(String decisionType, BigDecimal requiredPercentage, BigDecimal delegatedLimit, int votingPeriodDays,
                             boolean requiresBoardResolution, boolean requiresShareholderResolution, String statutoryNote,
                             String description) {}

    @GetMapping("/policies")
    public List<PolicyView> policies() {
        if (!canView(CurrentUser.get())) throw ApiException.forbidden("Not permitted");
        return policies.findAllByOrderByDecisionType().stream().map(p -> new PolicyView(p.getDecisionType(), p.getRequiredPercentage(),
                p.getDelegatedLimit(), p.getVotingPeriodDays(), p.isRequiresBoardResolution(), p.isRequiresShareholderResolution(),
                p.getStatutoryNote(), p.getDescription())).toList();
    }

    public record PolicyUpdate(@NotNull BigDecimal requiredPercentage, BigDecimal delegatedLimit, Integer votingPeriodDays) {}

    @PutMapping("/policies/{decisionType}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PolicyView updatePolicy(@PathVariable String decisionType, @RequestBody PolicyUpdate r) {
        var p = service.updatePolicy(decisionType, r.requiredPercentage(), r.delegatedLimit(), r.votingPeriodDays());
        return new PolicyView(p.getDecisionType(), p.getRequiredPercentage(), p.getDelegatedLimit(), p.getVotingPeriodDays(),
                p.isRequiresBoardResolution(), p.isRequiresShareholderResolution(), p.getStatutoryNote(), p.getDescription());
    }
}
