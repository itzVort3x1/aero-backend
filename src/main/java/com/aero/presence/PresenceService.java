package com.aero.presence;

import com.aero.identity.UserEntity;
import com.aero.identity.UserRepository;
import com.aero.sharing.TripAccessService;
import com.aero.sharing.TripRole;
import com.google.common.collect.ImmutableList;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Coordinates online presence heartbeats and live Server-Sent Events (SSE) streams per trip.
 */
@Service
public class PresenceService {

    private final PresenceStore presenceStore;
    private final UserRepository userRepository;
    private final TripAccessService accessService;
    private final long ttlSeconds;

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public PresenceService(
            PresenceStore presenceStore,
            UserRepository userRepository,
            TripAccessService accessService,
            @Value("${app.presence.ttl-seconds:45}") long ttlSeconds) {
        this.presenceStore = presenceStore;
        this.userRepository = userRepository;
        this.accessService = accessService;
        this.ttlSeconds = ttlSeconds;
    }

    public record OnlineViewer(UUID userId, String displayName, String activeScreen) {}

    public ImmutableList<OnlineViewer> heartbeat(UUID tripId, UUID userId, String activeScreen) {
        accessService.requireRole(tripId, userId, TripRole.VIEWER);
        String name = userRepository.findById(userId)
                .map(UserEntity::getDisplayName)
                .orElse("Traveler");
        String screen = (activeScreen == null || activeScreen.isBlank()) ? "timeline" : activeScreen;

        ImmutableList<OnlineViewer> active = presenceStore.recordHeartbeat(tripId, userId, name, screen, ttlSeconds);
        broadcast(tripId, active);
        return active;
    }

    public ImmutableList<OnlineViewer> getActiveViewers(UUID tripId) {
        return presenceStore.listActive(tripId, ttlSeconds);
    }

    public ImmutableList<OnlineViewer> getActiveViewersForUser(UUID tripId, UUID userId) {
        accessService.requireRole(tripId, userId, TripRole.VIEWER);
        return getActiveViewers(tripId);
    }

    public SseEmitter subscribe(UUID tripId, UUID userId) {
        accessService.requireRole(tripId, userId, TripRole.VIEWER);
        SseEmitter emitter = new SseEmitter(0L);
        var list = emitters.computeIfAbsent(tripId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        emitter.onCompletion(() -> list.remove(emitter));
        emitter.onTimeout(() -> list.remove(emitter));
        emitter.onError(e -> list.remove(emitter));

        try {
            emitter.send(SseEmitter.event().name("presence").data(getActiveViewers(tripId)));
        } catch (IOException ignored) {
            list.remove(emitter);
        }
        return emitter;
    }

    private void broadcast(UUID tripId, ImmutableList<OnlineViewer> viewers) {
        var list = emitters.get(tripId);
        if (list == null || list.isEmpty()) return;
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("presence").data(viewers));
            } catch (IOException e) {
                list.remove(emitter);
            }
        }
    }
}
