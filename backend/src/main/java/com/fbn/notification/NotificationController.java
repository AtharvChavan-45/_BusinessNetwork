package com.fbn.notification;

import com.fbn.common.ApiException;
import com.fbn.common.PageResponse;
import com.fbn.common.Pages;
import com.fbn.security.CurrentUser;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationRepository repo;
    private final SseHub hub;

    public NotificationController(NotificationRepository repo, SseHub hub) {
        this.repo = repo;
        this.hub = hub;
    }

    public record NotificationDto(UUID id, String title, String message, String type, String link, boolean read, Instant createdAt) {}

    @GetMapping
    public PageResponse<NotificationDto> mine(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var p = Pages.of(page, size, null, Set.of("createdAt"), "createdAt");
        return PageResponse.of(repo.findByUserId(CurrentUser.get().id(), p),
                n -> new NotificationDto(n.getId(), n.getTitle(), n.getMessage(), n.getNotificationType(), n.getLink(), n.isRead(), n.getCreatedAt()));
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() {
        return Map.of("count", repo.countByUserIdAndIsReadFalse(CurrentUser.get().id()));
    }

    @PostMapping("/{id}/read")
    @Transactional
    public void markRead(@PathVariable UUID id) {
        Notification n = repo.findById(id).filter(x -> x.getUserId().equals(CurrentUser.get().id()))
                .orElseThrow(() -> ApiException.notFound("Notification"));
        n.setRead(true);
        n.setReadAt(Instant.now());
    }

    @PostMapping("/read-all")
    @Transactional
    public Map<String, Integer> markAll() {
        return Map.of("updated", repo.markAllRead(CurrentUser.get().id(), Instant.now()));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return hub.register(CurrentUser.get().id());
    }
}
