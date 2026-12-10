package com.fbn.notification;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Holds open Server-Sent Event connections per user and pushes real-time notifications. */
@Component
public class SseHub {
    private final Map<UUID, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter register(UUID userId) {
        SseEmitter e = new SseEmitter(30 * 60 * 1000L);
        emitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>()).add(e);
        Runnable remove = () -> emitters.getOrDefault(userId, List.of()).remove(e);
        e.onCompletion(remove);
        e.onTimeout(remove);
        e.onError(t -> remove.run());
        try {
            e.send(SseEmitter.event().name("connected").data("ok"));
        } catch (IOException ex) {
            remove.run();
        }
        return e;
    }

    public void send(UUID userId, Object payload) {
        for (SseEmitter e : emitters.getOrDefault(userId, List.of())) {
            try {
                e.send(SseEmitter.event().name("notification").data(payload));
            } catch (Exception ex) {
                emitters.getOrDefault(userId, List.of()).remove(e);
            }
        }
    }

    @Scheduled(fixedRate = 25_000)
    void heartbeat() {
        emitters.forEach((u, list) -> list.forEach(e -> {
            try {
                e.send(SseEmitter.event().comment("ping"));
            } catch (Exception ex) {
                list.remove(e);
            }
        }));
    }
}
