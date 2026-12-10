package com.fbn.distribution;

import com.fbn.distribution.DistributionEntities.DistributionBatch;
import com.fbn.distribution.DistributionEntities.ProfitDistribution;
import com.fbn.distribution.DistributionService.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/distributions")
public class DistributionController {
    private final DistributionService service;

    public DistributionController(DistributionService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public List<Map<String, Object>> list() { return service.list(); }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('SHAREHOLDER')")
    public List<Map<String, Object>> mine() { return service.mine(); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public BatchView view(@PathVariable UUID id) { return service.view(id); }

    @PostMapping
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public DistributionBatch propose(@RequestBody ProposeRequest r) { return service.propose(r); }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasRole('ACCOUNTANT')")
    public DistributionBatch verify(@PathVariable UUID id) { return service.verifyAccounting(id); }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public DistributionBatch submit(@PathVariable UUID id, @RequestBody LegalRequest r) { return service.legalAndSubmit(id, r); }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public DistributionBatch cancel(@PathVariable UUID id, @RequestParam(required = false) String reason) { return service.cancel(id, reason); }

    @PostMapping("/entries/{rowId}/pay")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','SUPER_ADMIN')")
    public ProfitDistribution pay(@PathVariable UUID rowId, @RequestBody PayRequest r) { return service.pay(rowId, r); }
}
