package com.fbn.audit;

import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/audit-logs")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','ACCOUNTANT')")
public class AuditController {
    private final AuditLogRepository repo;

    public AuditController(AuditLogRepository repo) { this.repo = repo; }

    public record AuditDto(UUID id, UUID userId, String action, String entityType, UUID entityId,
                           String oldValues, String newValues, String ipAddress, Instant createdAt) {}

    @GetMapping
    public PageResponse<AuditDto> list(@RequestParam(required = false) String entityType,
                                       @RequestParam(required = false) UUID entityId,
                                       @RequestParam(required = false) UUID userId,
                                       @RequestParam(required = false) String action,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        var p = Pages.of(page, size, null, Set.of("createdAt"), "createdAt");
        return PageResponse.of(repo.search(entityType, entityId, userId, action, from, to, p),
                a -> new AuditDto(a.getId(), a.getUserId(), a.getAction(), a.getEntityType(), a.getEntityId(),
                        a.getOldValues(), a.getNewValues(), a.getIpAddress(), a.getCreatedAt()));
    }
}
