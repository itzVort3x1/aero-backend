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

    private static final String DEFAULT_VIEWER_NAME = "Traveler";
    private static final String DEFAULT_SCREEN = "timeline";
    private static final String SSE_EVENT_NAME = "presence";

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
                .orElse(DEFAULT_VIEWER_NAME);
        String screen = (activeScreen == null || activeScreen.isBlank()) ? DEFAULT_SCREEN : activeScreen;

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
        CopyOnWriteArrayList<SseEmitter> tripEmitters =
                emitters.computeIfAbsent(tripId, ignored -> new CopyOnWriteArrayList<>());
        tripEmitters.add(emitter);
        registerLifecycleCallbacks(tripId, emitter);
        sendPresenceSnapshot(tripId, emitter, getActiveViewers(tripId));
        return emitter;
    }

    int activeSubscriberCount(UUID tripId) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(tripId);
        return list != null ? list.size() : 0;
    }

    private void registerLifecycleCallbacks(UUID tripId, SseEmitter emitter) {
        Runnable cleanup = () -> removeEmitter(tripId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());
    }

    private void broadcast(UUID tripId, ImmutableList<OnlineViewer> viewers) {
        CopyOnWriteArrayList<SseEmitter> tripEmitters = emitters.get(tripId);
        if (tripEmitters == null || tripEmitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : tripEmitters) {
            sendPresenceSnapshot(tripId, emitter, viewers);
        }
    }

    private void sendPresenceSnapshot(
            UUID tripId,
            SseEmitter emitter,
            ImmutableList<OnlineViewer> viewers) {
        try {
            emitter.send(SseEmitter.event().name(SSE_EVENT_NAME).data(viewers));
        } catch (IOException ex) {
            removeEmitter(tripId, emitter);
        }
    }

    private void removeEmitter(UUID tripId, SseEmitter emitter) {
        emitters.computeIfPresent(tripId, (ignored, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
