package com.payflow.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Fallback limiter used only when Redis is explicitly disabled (e.g., isolated H2 unit tests).
 */
@Component
@ConditionalOnProperty(name = "payflow.rate-limit.redis-enabled", havingValue = "false")
public class NoOpRateLimiter implements RateLimiter {

    @Override
    public RateLimitResult check(String key, long limit, Duration window) {
        return new RateLimitResult(true, limit, limit, 0L);
    }
}
