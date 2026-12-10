package com.fbn.approval;

import java.util.UUID;

/**
 * Published synchronously inside the deciding transaction, so the owning module (proposal, expense, share
 * register ...) updates its own state atomically with the approval outcome.
 */
public record ApprovalDecidedEvent(UUID approvalId, ApprovalType type, UUID referenceId, String outcome) {
    public boolean approved() { return "APPROVED".equals(outcome); }
}
