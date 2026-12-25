package com.payflow.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Atomic fixed-window rate limiter backed by Redis Lua scripting.
 * Using Lua guarantees INCR and EXPIRE execute atomically so keys never leak without a TTL.
 */
@Component
@ConditionalOnProperty(name = "payflow.rate-limit.redis-enabled", havingValue = "true", matchIfMissing = true)
public class RedisRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);

    private static final String FIXED_WINDOW_LUA = """
            local current = redis.call('INCR', KEYS[1])
            if current == 1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
            end
            local ttl = redis.call('TTL', KEYS[1])
            return {current, ttl}
            """;

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;
    private final DefaultRedisScript<List> script;

    public RedisRateLimiter(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.script = new DefaultRedisScript<>();
        this.script.setScriptText(FIXED_WINDOW_LUA);
        this.script.setResultType(List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RateLimitResult check(String key, long limit, Duration window) {
        long windowSeconds = Math.max(1L, window.toSeconds());
        try {
            List<Object> result = redisTemplate.execute(
                    script,
                    List.of(key),
                    String.valueOf(windowSeconds)
            );
            if (result == null || result.size() < 2) {
                return handleUnavailable(limit, windowSeconds);
            }
            long count = ((Number) result.get(0)).longValue();
            long ttl = Math.max(1L, ((Number) result.get(1)).longValue());
            boolean allowed = count <= limit;
            long remaining = Math.max(0L, limit - count);
            return new RateLimitResult(allowed, limit, remaining, allowed ? 0L : ttl);
        } catch (RuntimeException ex) {
            log.warn("Redis rate limiter unavailable for key '{}': {}", key, ex.getMessage());
            return handleUnavailable(limit, windowSeconds);
        }
    }

    private RateLimitResult handleUnavailable(long limit, long windowSeconds) {
        if (properties.isFailOpen()) {
            return new RateLimitResult(true, limit, limit, 0L);
        }
        return new RateLimitResult(false, limit, 0L, windowSeconds);
    }
}
