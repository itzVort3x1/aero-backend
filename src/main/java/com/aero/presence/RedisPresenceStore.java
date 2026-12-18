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

@Component
@ConditionalOnProperty(name = "app.presence.store", havingValue = "redis", matchIfMissing = true)
public class RedisPresenceStore implements PresenceStore {

    private final StringRedisTemplate redis;

    public RedisPresenceStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> recordHeartbeat(
            UUID tripId, UUID userId, String displayName, String activeScreen, long ttlSeconds) {
        String key = "presence:trip:" + tripId;
        double now = Instant.now().getEpochSecond();
        String safeName = displayName.replace("|", "");
        String safeScreen = activeScreen.replace("|", "");
        String value = userId + "|" + safeName + "|" + safeScreen;

        Set<String> existing = redis.opsForZSet().range(key, 0, -1);
        if (existing != null) {
            for (String entry : ImmutableSet.copyOf(existing)) {
                if (entry.startsWith(userId + "|")) {
                    redis.opsForZSet().remove(key, entry);
                }
            }
        }
        redis.opsForZSet().add(key, value, now);
        redis.expire(key, Duration.ofSeconds(ttlSeconds * 2));
        return listActive(tripId, ttlSeconds);
    }

    @Override
    public ImmutableList<PresenceService.OnlineViewer> listActive(UUID tripId, long ttlSeconds) {
        String key = "presence:trip:" + tripId;
        double cutoff = Instant.now().getEpochSecond() - ttlSeconds;
        redis.opsForZSet().removeRangeByScore(key, 0, cutoff);

        Set<String> raw = redis.opsForZSet().range(key, 0, -1);
        if (raw == null || raw.isEmpty()) {
            return ImmutableList.of();
        }
        ImmutableList.Builder<PresenceService.OnlineViewer> builder = ImmutableList.builder();
        for (String entry : raw) {
            String[] parts = entry.split("\\|", 3);
            if (parts.length == 3) {
                builder.add(new PresenceService.OnlineViewer(UUID.fromString(parts[0]), parts[1], parts[2]));
            }
        }
        return builder.build();
    }
}
