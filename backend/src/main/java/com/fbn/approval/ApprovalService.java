package com.fbn.approval;

import com.fbn.approval.ApprovalEntities.*;
import com.fbn.approval.ApprovalRepositories.*;
import com.fbn.audit.AuditService;
import com.fbn.blockchain.BlockchainOutboxService;
import com.fbn.common.ApiException;
import com.fbn.common.RequestContext;
import com.fbn.config.FbnProperties;
import com.fbn.notification.NotificationService;
import com.fbn.notification.NotificationType;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.shareholder.OwnershipService;
import com.fbn.shareholder.ShareEntities.Shareholder;
import com.fbn.shareholder.ShareRepositories.ShareholderRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Weighted shareholder approval engine.
 *
 * - Voting power is snapshotted at the record date from LEGALLY RECORDED voting shares (never typed in).
 * - One vote per eligible shareholder (DB unique constraint) and votes are immutable (DB trigger).
 * - Tallies are computed in whole shares (exact integer arithmetic) under a row lock.
 * - Thresholds are INTERNAL governance policy; they never replace statutory requirements (Board/AGM/special
 *   resolutions), which are tracked separately in the statutory note and evidenced by documents.
 */
@Service
public class ApprovalService {
    private final ApprovalRepository approvals;
    private final PolicyRepository policies;
    private final EligibleVoterRepository voters;
    private final VoteRepository votes;
    private final HistoryRepository history;
    private final OwnershipService ownership;
    private final ShareholderRepository shareholders;
    private final ApplicationEventPublisher events;
    private final NotificationService notifications;
    private final AuditService audit;
    private final BlockchainOutboxService outbox;
    private final FbnProperties props;

    public ApprovalService(ApprovalRepository approvals, PolicyRepository policies, EligibleVoterRepository voters,
                           VoteRepository votes, HistoryRepository history, OwnershipService ownership,
                           ShareholderRepository shareholders, ApplicationEventPublisher events,
                           NotificationService notifications, AuditService audit, BlockchainOutboxService outbox,
                           FbnProperties props) {
        this.approvals = approvals;
        this.policies = policies;
        this.voters = voters;
        this.votes = votes;
        this.history = history;
        this.ownership = ownership;
        this.shareholders = shareholders;
        this.events = events;
        this.notifications = notifications;
        this.audit = audit;
        this.outbox = outbox;
        this.props = props;
    }

    public ApprovalPolicy policy(ApprovalType type) {
        return policies.findByDecisionType(type.name()).orElseThrow(() -> new IllegalStateException("No approval policy for " + type));
    }

    /** True when the amount is within the delegated authority limit for this decision type. */
    public boolean withinDelegatedLimit(ApprovalType type, BigDecimal amount) {
        BigDecimal limit = policy(type).getDelegatedLimit();
        return limit != null && amount != null && amount.compareTo(limit) <= 0;
    }

    @Transactional
    public Approval open(ApprovalType type, UUID referenceId, String title, String description, BigDecimal amount) {
        ApprovalPolicy p = policy(type);
        LocalDate recordDay = LocalDate.now(props.zone());
        Map<UUID, Long> snapshot = ownership.votingSharesOn(recordDay);
        long total = snapshot.values().stream().mapToLong(Long::longValue).sum();
        if (total == 0) throw ApiException.rule("No legally recorded voting shares exist yet, so a shareholder vote cannot be held");

        Approval a = new Approval();
        a.setApprovalType(type);
        a.setReferenceId(referenceId);
        a.setTitle(title);
        a.setDescription(description);
        a.setAmount(amount);
        a.setRequestedBy(CurrentUser.get().id());
        a.setRequiredPercentage(p.getRequiredPercentage());
        Instant now = Instant.now();
        a.setRecordDate(now);
        a.setDeadline(now.plus(p.getVotingPeriodDays(), ChronoUnit.DAYS));
        a.setStatutoryNote(p.getStatutoryNote());
        approvals.save(a);

        List<UUID> voterUserIds = new ArrayList<>();
        snapshot.forEach((shId, shares) -> {
            EligibleVoter v = new EligibleVoter();
            v.setApprovalId(a.getId());
            v.setShareholderId(shId);
            v.setVotingShares(shares);
            v.setVotingPower(BigDecimal.valueOf(shares).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(total), 6, RoundingMode.HALF_UP));
            voters.save(v);
            shareholders.findById(shId).map(Shareholder::getUserId).ifPresent(voterUserIds::add);
        });
        addHistory(a.getId(), "OPENED", null, "PENDING", "Required " + p.getRequiredPercentage() + "% weighted approval; "
                + snapshot.size() + " eligible voters; record date " + recordDay);
        audit.log("APPROVAL_OPENED", "Approval", a.getId(), Map.of("type", type, "referenceId", referenceId, "title", title));
        notifications.notifyAll(voterUserIds, NotificationType.VOTING_REQUIRED, "Your vote is required",
                title + " — voting closes " + a.getDeadline().atZone(props.zone()).toLocalDate(), "/shareholder/approvals/" + a.getId());
        return a;
    }

    public record VoteRequest(String choice, String comment) {}

    @Transactional
    public Approval vote(UUID approvalId, VoteRequest r) {
        AuthUser me = CurrentUser.get();
        String choice = r.choice() == null ? "" : r.choice().toUpperCase(Locale.ROOT);
        if (!Set.of("APPROVE", "REJECT", "ABSTAIN").contains(choice)) throw ApiException.badRequest("Vote must be APPROVE, REJECT or ABSTAIN");
        Shareholder sh = shareholders.findByUserId(me.id()).orElseThrow(() -> ApiException.forbidden("Only shareholders can vote"));
        Approval a = approvals.findForUpdate(approvalId).orElseThrow(() -> ApiException.notFound("Approval"));
        if (!"PENDING".equals(a.getStatus())) throw ApiException.rule("Voting on this item is closed (" + a.getStatus() + ")");
        if (Instant.now().isAfter(a.getDeadline())) throw ApiException.rule("The voting deadline has passed");
        EligibleVoter ev = voters.findByApprovalIdAndShareholderId(approvalId, sh.getId())
                .orElseThrow(() -> ApiException.forbidden("You did not hold voting shares on the record date for this decision"));
        if (votes.existsByApprovalIdAndShareholderId(approvalId, sh.getId())) throw ApiException.conflict("You have already voted on this item");

        Vote v = new Vote();
        v.setApprovalId(approvalId);
        v.setShareholderId(sh.getId());
        v.setVotingShares(ev.getVotingShares());
        v.setVotingPower(ev.getVotingPower());
        v.setVoteChoice(choice);
        v.setComment(r.comment());
        v.setIpAddress(RequestContext.clientIp());
        votes.saveAndFlush(v);
        addHistory(a.getId(), "VOTE_CAST", a.getStatus(), a.getStatus(), sh.getShareholderCode() + " voted " + choice
                + " with " + ev.getVotingPower().stripTrailingZeros().toPlainString() + "% voting power");
        audit.log("VOTE_CAST", "Approval", a.getId(), Map.of("shareholder", sh.getShareholderCode(), "choice", choice));
        tally(a);
        return a;
    }

    private void tally(Approval a) {
        List<EligibleVoter> eligible = voters.findByApprovalId(a.getId());
        long total = eligible.stream().mapToLong(EligibleVoter::getVotingShares).sum();
        long approve = 0, reject = 0;
        for (Vote v : votes.findByApprovalIdOrderByVotedAt(a.getId())) {
            if ("APPROVE".equals(v.getVoteChoice())) approve += v.getVotingShares();
            else if ("REJECT".equals(v.getVoteChoice())) reject += v.getVotingShares();
        }
        a.setCurrentApprovalPercentage(OwnershipService.pct(approve, total));
        a.setCurrentRejectionPercentage(OwnershipService.pct(reject, total));
        BigDecimal required = a.getRequiredPercentage();
        // exact comparison in shares: approve/total >= required/100  <=>  approve*100 >= required*total
        BigDecimal approveScaled = BigDecimal.valueOf(approve).multiply(BigDecimal.valueOf(100));
        BigDecimal needed = required.multiply(BigDecimal.valueOf(total));
        // remaining shares cannot lift approval to the threshold -> rejected
        BigDecimal maxPossible = BigDecimal.valueOf(total - reject).multiply(BigDecimal.valueOf(100));
        if (approveScaled.compareTo(needed) >= 0) decide(a, "APPROVED", "Threshold reached");
        else if (maxPossible.compareTo(needed) < 0) decide(a, "REJECTED", "Threshold can no longer be reached");
        else approvals.save(a);
    }

    private void decide(Approval a, String outcome, String reason) {
        String from = a.getStatus();
        a.setStatus(outcome);
        a.setCompletedAt(Instant.now());
        approvals.saveAndFlush(a);
        addHistory(a.getId(), "DECIDED", from, outcome, reason + " (approve " + a.getCurrentApprovalPercentage().stripTrailingZeros().toPlainString()
                + "%, reject " + a.getCurrentRejectionPercentage().stripTrailingZeros().toPlainString() + "%)");
        audit.log("APPROVAL_" + outcome, "Approval", a.getId(), Map.of("type", a.getApprovalType(), "reason", reason));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("approvalType", a.getApprovalType().name());
        payload.put("referenceId", a.getReferenceId().toString());
        payload.put("outcome", outcome);
        payload.put("approvalPercent", a.getCurrentApprovalPercentage().toPlainString());
        payload.put("requiredPercent", a.getRequiredPercentage().toPlainString());
        payload.put("votesHash", votesHash(a.getId()));
        outbox.record("APPROVAL_DECISION", "Approval", a.getId(), payload);
        events.publishEvent(new ApprovalDecidedEvent(a.getId(), a.getApprovalType(), a.getReferenceId(), outcome));
        List<UUID> userIds = new ArrayList<>();
        voters.findByApprovalId(a.getId()).forEach(v -> shareholders.findById(v.getShareholderId()).ifPresent(s -> userIds.add(s.getUserId())));
        userIds.add(a.getRequestedBy());
        notifications.notifyAll(userIds, NotificationType.APPROVAL_DECIDED, a.getTitle() + ": " + outcome.toLowerCase(),
                reason, "/shareholder/approvals/" + a.getId());
    }

    /** Hash of all votes (shareholder, choice, power, time) so the blockchain anchors the exact voting record. */
    private String votesHash(UUID approvalId) {
        StringBuilder sb = new StringBuilder();
        for (Vote v : votes.findByApprovalIdOrderByVotedAt(approvalId)) {
            sb.append(v.getShareholderId()).append(':').append(v.getVoteChoice()).append(':')
                    .append(v.getVotingShares()).append(':').append(v.getVotedAt()).append(';');
        }
        return com.fbn.common.Hashing.sha256(sb.toString());
    }

    @Transactional
    public Approval cancel(UUID approvalId, String reason) {
        AuthUser me = CurrentUser.get();
        Approval a = approvals.findForUpdate(approvalId).orElseThrow(() -> ApiException.notFound("Approval"));
        if (!"PENDING".equals(a.getStatus())) throw ApiException.rule("Only pending approvals can be withdrawn");
        if (!a.getRequestedBy().equals(me.id()) && !me.isAdmin()) throw ApiException.forbidden("Only the requester can withdraw this");
        if (!votes.findByApprovalIdOrderByVotedAt(approvalId).isEmpty()) throw ApiException.rule("Voting has started; the item cannot be withdrawn");
        decide(a, "CANCELLED", "Withdrawn: " + Objects.toString(reason, ""));
        return a;
    }

    /** Closes overdue votes as EXPIRED. Idempotent; run by the scheduler. */
    @Transactional
    public int expireOverdue() {
        int n = 0;
        for (UUID id : approvals.findOverdue(Instant.now())) {
            Approval a = approvals.findForUpdate(id).orElse(null);
            if (a != null && "PENDING".equals(a.getStatus()) && Instant.now().isAfter(a.getDeadline())) {
                decide(a, "EXPIRED", "Voting deadline passed without reaching the threshold");
                n++;
            }
        }
        return n;
    }

    private void addHistory(UUID approvalId, String action, String from, String to, String details) {
        ApprovalHistory h = new ApprovalHistory();
        h.setApprovalId(approvalId);
        h.setAction(action);
        h.setFromStatus(from);
        h.setToStatus(to);
        h.setActorUserId(CurrentUser.find().map(AuthUser::id).orElse(com.fbn.finance.LedgerService.SYSTEM_USER_ID));
        h.setDetails(details);
        history.save(h);
    }

    @Transactional
    public ApprovalPolicy updatePolicy(String decisionType, BigDecimal requiredPercentage, BigDecimal delegatedLimit, Integer votingDays) {
        AuthUser me = CurrentUser.get();
        ApprovalPolicy p = policies.findByDecisionType(decisionType).orElseThrow(() -> ApiException.notFound("Policy"));
        if (requiredPercentage == null || requiredPercentage.compareTo(new BigDecimal("50")) <= 0
                || requiredPercentage.compareTo(new BigDecimal("100")) > 0) {
            throw ApiException.rule("Required approval must be more than 50% and at most 100%");
        }
        Map<String, Object> before = Map.of("required", p.getRequiredPercentage(), "limit", String.valueOf(p.getDelegatedLimit()), "days", p.getVotingPeriodDays());
        p.setRequiredPercentage(requiredPercentage);
        p.setDelegatedLimit(delegatedLimit);
        if (votingDays != null) p.setVotingPeriodDays(votingDays);
        p.setUpdatedBy(me.id());
        p.setUpdatedAt(Instant.now());
        outbox.record("APPROVAL_POLICY_CHANGE", "ApprovalPolicy", p.getId(), Map.of("decisionType", decisionType,
                "requiredPercent", requiredPercentage.toPlainString(), "delegatedLimit", String.valueOf(delegatedLimit)));
        audit.log("APPROVAL_POLICY_UPDATED", "ApprovalPolicy", p.getId(), before,
                Map.of("required", requiredPercentage, "limit", String.valueOf(delegatedLimit), "days", p.getVotingPeriodDays()));
        return p;
    }
}
