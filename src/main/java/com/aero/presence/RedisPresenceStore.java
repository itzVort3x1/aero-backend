package com.aero.presence;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Redis ZSET-backed presence store using epoch timestamps as expiry scores.
 */
@Component
@ConditionalOnProperty(name = "app.presence.store", havingValue = "redis", matchIfMissing = true)
public class RedisPresenceStore implements PresenceStore {

    private static final String KEY_PREFIX = "presence:trip:";
    private static final String DELIMITER = "|";
    private static final String SPLIT_REGEX = "\\|";
    private static final int ENTRY_SEGMENT_COUNT = 3;

    private final StringRedisTemplate redis;

    public RedisPresenceStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> recordHeartbeat(
            UUID tripId, UUID userId, String displayName, String activeScreen, long ttlSeconds) {
        String key = KEY_PREFIX + tripId;
        double nowEpochSeconds = Instant.now().getEpochSecond();
        String entry = encodeEntry(userId, displayName, activeScreen);

        Set<String> existing = redis.opsForZSet().range(key, 0, -1);
        if (existing != null) {
            String userPrefix = userId + DELIMITER;
            for (String previous : ImmutableSet.copyOf(existing)) {
                if (previous.startsWith(userPrefix)) {
                    redis.opsForZSet().remove(key, previous);
                }
            }
        }
        redis.opsForZSet().add(key, entry, nowEpochSeconds);
        redis.expire(key, Duration.ofSeconds(Math.max(1, ttlSeconds * 2)));
        return listActive(tripId, ttlSeconds);
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> listActive(UUID tripId, long ttlSeconds) {
        String key = KEY_PREFIX + tripId;
        double cutoff = Instant.now().getEpochSecond() - ttlSeconds;
        redis.opsForZSet().removeRangeByScore(key, 0, cutoff);

        Set<String> raw = redis.opsForZSet().range(key, 0, -1);
        if (raw == null || raw.isEmpty()) {
            return ImmutableList.of();
        }
        ImmutableList.Builder<PresenceService.OnlineViewer> viewers = ImmutableList.builder();
        for (String entry : raw) {
            PresenceService.OnlineViewer decoded = decodeEntry(entry);
            if (decoded != null) {
                viewers.add(decoded);
            }
        }
        return viewers.build();
    }

    private static String encodeEntry(UUID userId, String displayName, String activeScreen) {
        return userId
                + DELIMITER + sanitizeSegment(displayName, "Traveler")
                + DELIMITER + sanitizeSegment(activeScreen, "timeline");
    }

    private static PresenceService.OnlineViewer decodeEntry(String entry) {
        String[] parts = entry.split(SPLIT_REGEX, ENTRY_SEGMENT_COUNT);
        if (parts.length != ENTRY_SEGMENT_COUNT) {
            return null;
        }
        try {
            return new PresenceService.OnlineViewer(UUID.fromString(parts[0]), parts[1], parts[2]);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String sanitizeSegment(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.replace(DELIMITER, "").trim();
    }
}
