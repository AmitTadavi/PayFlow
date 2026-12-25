package com.payflow.ratelimit;

import java.time.Duration;

public interface RateLimiter {

    RateLimitResult check(String key, long limit, Duration window);
}
