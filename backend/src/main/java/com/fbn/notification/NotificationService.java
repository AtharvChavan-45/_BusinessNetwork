package com.fbn.notification;

import com.fbn.user.RoleName;
import com.fbn.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class NotificationService {
    private final NotificationRepository repo;
    private final SseHub hub;
    private final UserRepository users;

    public NotificationService(NotificationRepository repo, SseHub hub, UserRepository users) {
        this.repo = repo;
        this.hub = hub;
        this.users = users;
    }

    @Transactional
    public void notify(UUID userId, NotificationType type, String title, String message, String link) {
        if (userId == null) return;
        Notification n = new Notification();
        n.setUserId(userId);
        n.setNotificationType(type.name());
        n.setTitle(title);
        n.setMessage(message);
        n.setLink(link);
        repo.save(n);
        Map<String, Object> payload = Map.of("id", n.getId(), "title", title, "message", message,
                "type", type.name(), "link", link == null ? "" : link, "createdAt", Instant.now().toString());
        // Push only after the surrounding transaction commits, so clients never see rolled-back events.
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { hub.send(userId, payload); }
            });
        } else {
            hub.send(userId, payload);
        }
    }

    @Transactional
    public void notifyAll(Collection<UUID> userIds, NotificationType type, String title, String message, String link) {
        userIds.stream().distinct().forEach(id -> notify(id, type, title, message, link));
    }

    @Transactional
    public void notifyRoles(List<RoleName> roles, NotificationType type, String title, String message, String link) {
        notifyAll(users.findActiveUserIdsWithRoles(roles), type, title, message, link);
    }
}
