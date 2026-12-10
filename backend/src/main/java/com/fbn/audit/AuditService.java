package com.fbn.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fbn.common.RequestContext;
import com.fbn.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Writes append-only audit records. Runs inside the caller's transaction so the audit trail commits
 * (or rolls back) atomically with the change it describes.
 */
@Service
public class AuditService {
    private final AuditLogRepository repo;
    private final ObjectMapper mapper;

    public AuditService(AuditLogRepository repo, ObjectMapper mapper) {
        this.repo = repo;
        this.mapper = mapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void log(String action, String entityType, UUID entityId, Object oldValues, Object newValues) {
        AuditLog a = new AuditLog();
        a.setUserId(CurrentUser.find().map(u -> u.id()).orElse(null));
        a.setAction(action);
        a.setEntityType(entityType);
        a.setEntityId(entityId);
        a.setOldValues(toJson(oldValues));
        a.setNewValues(toJson(newValues));
        a.setIpAddress(RequestContext.clientIp());
        a.setUserAgent(RequestContext.userAgent());
        repo.save(a);
    }

    public void log(String action, String entityType, UUID entityId, Object newValues) {
        log(action, entityType, entityId, null, newValues);
    }

    private String toJson(Object o) {
        if (o == null) return null;
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return "{\"error\":\"unserializable\"}";
        }
    }
}
