package com.contractai.security.ratelimit;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Distributed Token Bucket rate limiter backed by an atomic Redis Lua script,
 * with an automatic thread-safe in-memory fallback when Redis is unavailable (e.g., unit tests).
 */
@Service
public class TokenBucketRateLimiter {

    private static final String TOKEN_BUCKET_LUA = """
            local key = KEYS[1]
            local capacity = tonumber(ARGV[1])
            local refill_per_sec = tonumber(ARGV[2])
            local now_ms = tonumber(ARGV[3])

            local data = redis.call('HMGET', key, 'tokens', 'last_ms')
            local tokens = tonumber(data[1])
            local last_ms = tonumber(data[2])

            if tokens == nil or last_ms == nil then
                tokens = capacity
                last_ms = now_ms
            else
                local elapsed_sec = math.max(0, (now_ms - last_ms) / 1000.0)
                tokens = math.min(capacity, tokens + (elapsed_sec * refill_per_sec))
                last_ms = now_ms
            end

            if tokens < 1.0 then
                redis.call('HMSET', key, 'tokens', tokens, 'last_ms', last_ms)
                redis.call('EXPIRE', key, 300)
                return 0
            end

            tokens = tokens - 1.0
            redis.call('HMSET', key, 'tokens', tokens, 'last_ms', last_ms)
            redis.call('EXPIRE', key, 300)
            return 1
            """;

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> luaScript;
    private final Map<String, BucketState> localBuckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redis = redisProvider.getIfAvailable();
        this.luaScript = new DefaultRedisScript<>(TOKEN_BUCKET_LUA, Long.class);
    }

    public boolean tryConsume(String bucketKey, int capacity, double refillPerSecond) {
        long nowMs = System.currentTimeMillis();

        if (redis != null) {
            try {
                Long allowed = redis.execute(
                        luaScript,
                        List.of("rl:" + bucketKey),
                        String.valueOf(capacity),
                        String.valueOf(refillPerSecond),
                        String.valueOf(nowMs)
                );
                if (allowed != null) {
                    return allowed == 1L;
                }
            } catch (Exception ignored) {
                // Fallback to local token bucket if Redis is temporarily unreachable
            }
        }

        return tryConsumeLocal(bucketKey, capacity, refillPerSecond, nowMs);
    }

    private synchronized boolean tryConsumeLocal(String bucketKey, int capacity, double refillPerSecond, long nowMs) {
        BucketState state = localBuckets.get(bucketKey);
        if (state == null) {
            state = new BucketState(capacity, nowMs);
        } else {
            double elapsedSec = Math.max(0.0, (nowMs - state.lastRefillMs) / 1000.0);
            double refilled = Math.min(capacity, state.tokens + (elapsedSec * refillPerSecond));
            state = new BucketState(refilled, nowMs);
        }

        if (state.tokens < 1.0) {
            localBuckets.put(bucketKey, state);
            return false;
        }

        localBuckets.put(bucketKey, new BucketState(state.tokens - 1.0, nowMs));
        return true;
    }

    public void resetAllLocal() {
        localBuckets.clear();
    }

    private record BucketState(double tokens, long lastRefillMs) {}
}
