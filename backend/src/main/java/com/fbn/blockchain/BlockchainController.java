package com.fbn.blockchain;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/blockchain")
@PreAuthorize("hasAnyRole('SHAREHOLDER','ACCOUNTANT','ADMIN','SUPER_ADMIN')")
public class BlockchainController {
    private final BlockchainVerificationService service;
    private final BlockchainPublisher publisher;

    public BlockchainController(BlockchainVerificationService service, BlockchainPublisher publisher) {
        this.service = service;
        this.publisher = publisher;
    }

    @GetMapping("/status")
    public Map<String, Object> status() { return service.status(); }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@RequestParam(required = false) String status, @RequestParam(required = false) String eventType,
                                            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return service.events(status, eventType, page, size);
    }

    @GetMapping("/events/{id}")
    public Map<String, Object> event(@PathVariable UUID id) { return service.event(id); }

    @GetMapping("/aggregate/{type}/{id}")
    public List<OutboxEvent> aggregate(@PathVariable String type, @PathVariable UUID id) { return service.forAggregate(type, id); }

    @GetMapping("/lookup")
    public List<Map<String, Object>> lookup(@RequestParam String sha256) { return service.findByHash(sha256.trim().toLowerCase()); }

    @PostMapping("/verify/local")
    public BlockchainVerificationService.LocalResult verifyLocal() { return service.verifyLocal(); }

    @PostMapping("/verify/network")
    @PreAuthorize("hasAnyRole('ACCOUNTANT','ADMIN','SUPER_ADMIN')")
    public BlockchainVerificationService.NetworkResult verifyNetwork() { return service.verifyNetwork(); }

    @PostMapping("/publish")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    public Map<String, Object> publishNow() {
        publisher.publish();
        return service.status();
    }
}
