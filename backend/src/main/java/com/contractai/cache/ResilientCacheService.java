package com.contractai.cache;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis-backed cache with automatic in-memory TTL fallback when Redis is disabled (e.g. unit tests).
 * Supports positive caching, negative caching, and atomic counters.
 */
@Service
public class ResilientCacheService {

    private final StringRedisTemplate redis;
    private final Map<String, LocalEntry> localCache = new ConcurrentHashMap<>();

    public ResilientCacheService(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redis = redisProvider.getIfAvailable();
    }

    public Optional<String> get(String key) {
        if (redis != null) {
            try {
                return Optional.ofNullable(redis.opsForValue().get(key));
            } catch (Exception ignored) {
                // Fallback to local cache if Redis is temporarily unreachable
            }
        }
        LocalEntry entry = localCache.get(key);
        if (entry == null) return Optional.empty();
        if (Instant.now().isAfter(entry.expiresAt())) {
            localCache.remove(key);
            return Optional.empty();
        }
        return Optional.of(entry.value());
    }

    public void set(String key, String value, Duration ttl) {
        if (redis != null) {
            try {
                redis.opsForValue().set(key, value, ttl);
                return;
            } catch (Exception ignored) {}
        }
        localCache.put(key, new LocalEntry(value, Instant.now().plus(ttl)));
    }

    public void delete(String key) {
        if (redis != null) {
            try {
                redis.delete(key);
            } catch (Exception ignored) {}
        }
        localCache.remove(key);
    }

    public void markNegative(String key, Duration ttl) {
        set("neg:" + key, "1", ttl);
    }

    public boolean isNegativelyCached(String key) {
        return get("neg:" + key).isPresent();
    }

    public long incrementCounter(String key, Duration ttl) {
        if (redis != null) {
            try {
                Long val = redis.opsForValue().increment(key);
                if (val != null && val == 1L) {
                    redis.expire(key, ttl);
                }
                return val != null ? val : 1L;
            } catch (Exception ignored) {}
        }
        LocalEntry existing = localCache.get(key);
        long next = 1L;
        Instant exp = Instant.now().plus(ttl);
        if (existing != null && Instant.now().isBefore(existing.expiresAt())) {
            next = Long.parseLong(existing.value()) + 1L;
            exp = existing.expiresAt();
        }
        localCache.put(key, new LocalEntry(String.valueOf(next), exp));
        return next;
    }

    private record LocalEntry(String value, Instant expiresAt) {}
}
