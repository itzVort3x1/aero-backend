package com.aero.presence;

import com.google.common.collect.ImmutableList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-dependency presence store for local development or single-instance tests without Redis.
 */
@Component
@ConditionalOnProperty(name = "app.presence.store", havingValue = "memory")
public class InMemoryPresenceStore implements PresenceStore {

    private record Entry(PresenceService.OnlineViewer viewer, Instant expiresAt) {}
    private final Map<UUID, Map<UUID, Entry>> store = new ConcurrentHashMap<>();

    @Override
    public ImmutableList<PresenceService.OnlineViewer> recordHeartbeat(
            UUID tripId, UUID userId, String displayName, String activeScreen, long ttlSeconds) {
        Instant exp = Instant.now().plusSeconds(ttlSeconds);
        store.computeIfAbsent(tripId, k -> new ConcurrentHashMap<>())
                .put(userId, new Entry(new PresenceService.OnlineViewer(userId, displayName, activeScreen), exp));
        return listActive(tripId, ttlSeconds);
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> listActive(UUID tripId, long ttlSeconds) {
        var map = store.get(tripId);
        if (map == null) return ImmutableList.of();
        Instant now = Instant.now();
        map.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
        return map.values().stream()
                .map(Entry::viewer)
                .collect(ImmutableList.toImmutableList());
    }
}
