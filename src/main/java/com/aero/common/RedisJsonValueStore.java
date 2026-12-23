package com.aero.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Reusable Redis JSON cache helper with non-blocking failure degradation so callers fall back
 * directly to their backing database if Redis is temporarily unavailable.
 */
@Component
public class RedisJsonValueStore {

    private static final Logger log = LoggerFactory.getLogger(RedisJsonValueStore.class);

    private final RedisOperations<String, String> redis;
    private final ObjectMapper objectMapper;

    @Autowired
    public RedisJsonValueStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this((RedisOperations<String, String>) redis, objectMapper);
    }

    public RedisJsonValueStore(RedisOperations<String, String> redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public <T> Optional<T> get(String key, Class<T> valueType) {
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(raw, valueType));
        } catch (Exception ex) {
            log.debug("Redis JSON cache read skipped for key {}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    public void put(String key, Object value, Duration ttl) {
        if (value == null || ttl == null || ttl.isZero() || ttl.isNegative()) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            redis.opsForValue().set(key, json, ttl);
        } catch (Exception ex) {
            log.debug("Redis JSON cache write skipped for key {}: {}", key, ex.getMessage());
        }
    }

    public void delete(String key) {
        try {
            redis.delete(key);
        } catch (Exception ex) {
            log.debug("Redis JSON cache delete skipped for key {}: {}", key, ex.getMessage());
        }
    }
}
