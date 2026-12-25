package com.payflow.ratelimit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisRateLimiterTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Test
    @SuppressWarnings("unchecked")
    void allowsRequestWithinLimitAndComputesRemaining() {
        RateLimitProperties props = new RateLimitProperties();
        RedisRateLimiter limiter = new RedisRateLimiter(redisTemplate, props);

        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString()))
                .thenReturn(List.of(3L, 45L));

        RateLimitResult result = limiter.check("payflow:rl:auth:1.2.3.4", 10L, Duration.ofSeconds(60));

        assertThat(result.allowed()).isTrue();
        assertThat(result.limit()).isEqualTo(10L);
        assertThat(result.remaining()).isEqualTo(7L);
        assertThat(result.retryAfterSeconds()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void blocksRequestExceedingLimitAndReturnsRetryAfter() {
        RateLimitProperties props = new RateLimitProperties();
        RedisRateLimiter limiter = new RedisRateLimiter(redisTemplate, props);

        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString()))
                .thenReturn(List.of(11L, 28L));

        RateLimitResult result = limiter.check("payflow:rl:auth:1.2.3.4", 10L, Duration.ofSeconds(60));

        assertThat(result.allowed()).isFalse();
        assertThat(result.remaining()).isZero();
        assertThat(result.retryAfterSeconds()).isEqualTo(28L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void respectsFailOpenAndFailClosedWhenRedisIsUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), anyString()))
                .thenThrow(new RuntimeException("Connection refused"));

        RateLimitProperties openProps = new RateLimitProperties();
        openProps.setFailOpen(true);
        assertThat(new RedisRateLimiter(redisTemplate, openProps)
                .check("k", 5L, Duration.ofSeconds(60)).allowed()).isTrue();

        RateLimitProperties closedProps = new RateLimitProperties();
        closedProps.setFailOpen(false);
        RateLimitResult closedResult = new RedisRateLimiter(redisTemplate, closedProps)
                .check("k", 5L, Duration.ofSeconds(60));
        assertThat(closedResult.allowed()).isFalse();
        assertThat(closedResult.retryAfterSeconds()).isEqualTo(60L);
    }
}
