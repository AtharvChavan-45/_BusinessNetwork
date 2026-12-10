package com.fbn.approval;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ApprovalScheduler {
    private static final Logger log = LoggerFactory.getLogger(ApprovalScheduler.class);
    private final ApprovalService service;

    public ApprovalScheduler(ApprovalService service) { this.service = service; }

    @Scheduled(cron = "0 */15 * * * *", zone = "Asia/Kolkata")
    public void expire() {
        try {
            int n = service.expireOverdue();
            if (n > 0) log.info("Expired {} overdue approvals", n);
        } catch (Exception e) {
            log.error("Approval expiry job failed", e);
        }
    }
}
