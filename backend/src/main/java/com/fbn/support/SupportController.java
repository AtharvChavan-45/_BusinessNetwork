package com.fbn.support;

import com.fbn.support.ComplaintService.*;
import com.fbn.support.RefundService.*;
import com.fbn.support.SupportEntities.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class SupportController {
    private final RefundService refunds;
    private final ComplaintService complaints;

    public SupportController(RefundService refunds, ComplaintService complaints) {
        this.refunds = refunds;
        this.complaints = complaints;
    }

    @GetMapping("/refunds")
    public List<Refund> refunds() { return refunds.list(); }

    @PostMapping("/refunds")
    @PreAuthorize("hasAnyRole('CUSTOMER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public Refund requestRefund(@RequestBody RefundRequest r) { return refunds.request(r); }

    @PostMapping("/refunds/{id}/decision")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public Refund decide(@PathVariable UUID id, @RequestBody Decision d) { return refunds.decide(id, d); }

    @PostMapping("/refunds/{id}/process")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    public Refund process(@PathVariable UUID id, @RequestBody(required = false) ProcessRequest r) { return refunds.process(id, r); }

    @GetMapping("/complaints")
    public List<Complaint> complaints(@RequestParam(required = false) String scope) { return complaints.list(scope); }

    @PostMapping("/complaints")
    @PreAuthorize("hasAnyRole('CUSTOMER','WORKER')")
    public Complaint create(@RequestBody CreateRequest r) { return complaints.create(r); }

    @GetMapping("/complaints/{id}")
    public ComplaintView view(@PathVariable UUID id) { return complaints.view(id); }

    @PostMapping("/complaints/{id}/assign")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Complaint assign(@PathVariable UUID id, @RequestBody AssignRequest r) { return complaints.assign(id, r); }

    @PostMapping("/complaints/{id}/status")
    public Complaint status(@PathVariable UUID id, @RequestBody StatusRequest r) { return complaints.changeStatus(id, r); }

    @PostMapping("/complaints/{id}/comments")
    public ComplaintHistory comment(@PathVariable UUID id, @RequestBody Map<String, String> body) { return complaints.comment(id, body.get("note")); }
}
