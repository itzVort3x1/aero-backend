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
        Instant expiresAt = Instant.now().plusSeconds(ttlSeconds);
        store.computeIfAbsent(tripId, ignored -> new ConcurrentHashMap<>())
                .put(userId, new Entry(new PresenceService.OnlineViewer(userId, displayName, activeScreen), expiresAt));
        return listActive(tripId, ttlSeconds);
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> listActive(UUID tripId, long ttlSeconds) {
        Map<UUID, Entry> tripViewers = store.get(tripId);
        if (tripViewers == null) {
            return ImmutableList.of();
        }
        Instant now = Instant.now();
        tripViewers.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
        if (tripViewers.isEmpty()) {
            store.remove(tripId, tripViewers);
            return ImmutableList.of();
        }
        return tripViewers.values().stream()
                .map(Entry::viewer)
                .collect(ImmutableList.toImmutableList());
    }
}
