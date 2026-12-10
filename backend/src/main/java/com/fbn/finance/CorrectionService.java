package com.fbn.finance;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fbn.approval.ApprovalDecidedEvent;
import com.fbn.approval.ApprovalEntities.Approval;
import com.fbn.approval.ApprovalService;
import com.fbn.approval.ApprovalType;
import com.fbn.audit.AuditService;
import com.fbn.common.ApiException;
import com.fbn.common.BaseEntity;
import com.fbn.config.FbnProperties;
import com.fbn.finance.FinanceRepositories.JournalEntryRepository;
import com.fbn.finance.LedgerService.Line;
import com.fbn.security.AuthUser;
import com.fbn.security.CurrentUser;
import com.fbn.user.RoleName;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.context.event.EventListener;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Correction workflow for posted entries:
 *  1. correction request (reason + proposed replacement lines)  2. shareholder approval (JOURNAL_CORRECTION policy)
 *  3. reversal entry  4. replacement entry  5. reason recorded  6. original preserved  7. full audit trail.
 */
@Service
public class CorrectionService {
    @Entity(name = "CorrectionRequest")
    @Table(name = "journal_correction_requests")
    @Getter
    @Setter
    public static class CorrectionRequest extends BaseEntity {
        private UUID journalEntryId;
        private String reason;
        @JdbcTypeCode(SqlTypes.JSON)
        private String proposedLines;
        private UUID requestedBy;
        private UUID approvalId;
        private UUID reversalEntryId;
        private UUID replacementEntryId;
        private String status = "PENDING_APPROVAL";
        @Version
        private long version;
        @CreationTimestamp
        @jakarta.persistence.Column(updatable = false)
        private Instant createdAt;
        private Instant completedAt;
    }

    public interface CorrectionRepository extends JpaRepository<CorrectionRequest, UUID> {
        List<CorrectionRequest> findAllByOrderByCreatedAtDesc();
    }

    public record ProposedLine(@NotBlank String accountCode, UUID businessId, @NotNull @DecimalMin("0") BigDecimal debit,
                               @NotNull @DecimalMin("0") BigDecimal credit, @Size(max = 500) String description) {}

    public record CorrectionBody(@NotNull UUID journalEntryId, @NotBlank @Size(max = 2000) String reason, List<@Valid ProposedLine> replacementLines) {}

    private final CorrectionRepository repo;
    private final JournalEntryRepository entries;
    private final ApprovalService approvals;
    private final LedgerService ledger;
    private final AuditService audit;
    private final ObjectMapper mapper;
    private final FbnProperties props;

    public CorrectionService(CorrectionRepository repo, JournalEntryRepository entries, ApprovalService approvals, LedgerService ledger,
                             AuditService audit, ObjectMapper mapper, FbnProperties props) {
        this.repo = repo;
        this.entries = entries;
        this.approvals = approvals;
        this.ledger = ledger;
        this.audit = audit;
        this.mapper = mapper;
        this.props = props;
    }

    @Transactional
    public CorrectionRequest request(CorrectionBody r) {
        AuthUser me = CurrentUser.get();
        if (!me.hasAny(RoleName.ACCOUNTANT, RoleName.ADMIN, RoleName.SUPER_ADMIN)) throw ApiException.forbidden("Not permitted");
        JournalEntry je = entries.findById(r.journalEntryId()).orElseThrow(() -> ApiException.notFound("Journal entry"));
        if (je.getReversalOfEntryId() != null) throw ApiException.rule("A reversal entry cannot be corrected");
        if (entries.findByReversalOfEntryId(je.getId()).isPresent()) throw ApiException.conflict("This entry has already been reversed");
        List<ProposedLine> lines = r.replacementLines() == null ? List.of() : r.replacementLines();
        if (!lines.isEmpty()) {
            BigDecimal dr = lines.stream().map(ProposedLine::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal cr = lines.stream().map(ProposedLine::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (dr.compareTo(cr) != 0 || lines.size() < 2) throw ApiException.rule("Replacement lines must balance (debit " + dr + " ≠ credit " + cr + ")");
            lines.forEach(l -> ledger.account(l.accountCode()));
        }
        CorrectionRequest c = new CorrectionRequest();
        c.setJournalEntryId(je.getId());
        c.setReason(r.reason());
        try {
            c.setProposedLines(mapper.writeValueAsString(lines));
        } catch (Exception e) {
            throw ApiException.badRequest("Invalid lines");
        }
        c.setRequestedBy(me.id());
        repo.save(c);
        Approval a = approvals.open(ApprovalType.JOURNAL_CORRECTION, c.getId(), "Correct journal entry " + je.getEntryNumber(),
                "Reason: " + r.reason() + ". The original entry stays unchanged; a reversal" + (lines.isEmpty() ? "" : " and a replacement entry")
                        + " will be posted after approval.", je.getTotalDebit());
        c.setApprovalId(a.getId());
        audit.log("CORRECTION_REQUESTED", "JournalEntry", je.getId(), Map.of("reason", r.reason(), "correctionId", c.getId()));
        return c;
    }

    @EventListener
    public void onDecision(ApprovalDecidedEvent e) {
        if (e.type() != ApprovalType.JOURNAL_CORRECTION) return;
        repo.findById(e.referenceId()).filter(c -> "PENDING_APPROVAL".equals(c.getStatus())).ifPresent(c -> {
            if (!e.approved()) {
                c.setStatus("REJECTED");
                c.setCompletedAt(Instant.now());
                return;
            }
            c.setStatus("APPROVED");
            apply(c);
        });
    }

    private void apply(CorrectionRequest c) {
        var reversal = ledger.reverse(c.getJournalEntryId(), c.getReason(), c.getId());
        c.setReversalEntryId(reversal.journalEntryId());
        List<ProposedLine> lines;
        try {
            lines = mapper.readValue(c.getProposedLines(), new TypeReference<>() {});
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        if (!lines.isEmpty()) {
            JournalEntry orig = entries.findById(c.getJournalEntryId()).orElseThrow();
            var replacement = ledger.post(null, "Replacement for " + orig.getEntryNumber() + ": " + c.getReason(), LocalDate.now(props.zone()),
                    "CORRECTION", c.getId(), lines.stream().map(l -> new Line(l.accountCode(), l.businessId(), l.debit(), l.credit(), l.description())).toList(),
                    null, null, c.getId());
            c.setReplacementEntryId(replacement.journalEntryId());
        }
        c.setStatus("APPLIED");
        c.setCompletedAt(Instant.now());
        audit.log("CORRECTION_APPLIED", "JournalEntry", c.getJournalEntryId(), Map.of("reversal", reversal.entryNumber(), "correctionId", c.getId()));
    }
}
