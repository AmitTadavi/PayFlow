package com.payflow.ratelimit;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private RateLimiter inMemoryLimiter() {
        Map<String, AtomicLong> counters = new ConcurrentHashMap<>();
        return (String key, long limit, Duration window) -> {
            long count = counters.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
            boolean allowed = count <= limit;
            return new RateLimitResult(allowed, limit, Math.max(0, limit - count), allowed ? 0 : window.toSeconds());
        };
    }

    @Test
    void returns429WithHeadersAfterLimitExceeded() throws Exception {
        RateLimitProperties props = new RateLimitProperties();
        props.setAuthLimit(2);
        props.setWindowSeconds(60);
        RateLimitFilter filter = new RateLimitFilter(inMemoryLimiter(), props, objectMapper);

        for (int i = 1; i <= 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            FilterChain chain = new MockFilterChain();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader("X-RateLimit-Limit")).isEqualTo("2");
            assertThat(res.getHeader("X-RateLimit-Remaining")).isEqualTo(String.valueOf(2 - i));
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/auth/login");
        blockedReq.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedRes.getContentAsString()).contains("Too Many Requests");

        // Different IP is unaffected
        MockHttpServletRequest otherIpReq = new MockHttpServletRequest("POST", "/api/auth/login");
        otherIpReq.setRemoteAddr("10.0.0.99");
        MockHttpServletResponse otherIpRes = new MockHttpServletResponse();
        filter.doFilter(otherIpReq, otherIpRes, new MockFilterChain());
        assertThat(otherIpRes.getStatus()).isEqualTo(200);
    }

    @Test
    void scopesTransferLimitsPerAuthenticatedUserAndSkipsHealthEndpoint() throws Exception {
        RateLimitProperties props = new RateLimitProperties();
        props.setTransferLimit(1);
        RateLimitFilter filter = new RateLimitFilter(inMemoryLimiter(), props, objectMapper);

        try {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("alice@payflow.test", null, List.of())
            );
            MockHttpServletRequest first = new MockHttpServletRequest("POST", "/api/transactions/transfer");
            MockHttpServletResponse firstRes = new MockHttpServletResponse();
            filter.doFilter(first, firstRes, new MockFilterChain());
            assertThat(firstRes.getStatus()).isEqualTo(200);

            MockHttpServletRequest second = new MockHttpServletRequest("POST", "/api/transactions/transfer");
            MockHttpServletResponse secondRes = new MockHttpServletResponse();
            filter.doFilter(second, secondRes, new MockFilterChain());
            assertThat(secondRes.getStatus()).isEqualTo(429);

            // Different user still allowed
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("bob@payflow.test", null, List.of())
            );
            MockHttpServletRequest bobReq = new MockHttpServletRequest("POST", "/api/transactions/transfer");
            MockHttpServletResponse bobRes = new MockHttpServletResponse();
            filter.doFilter(bobReq, bobRes, new MockFilterChain());
            assertThat(bobRes.getStatus()).isEqualTo(200);

            // Health endpoint has no rate-limit headers
            MockHttpServletRequest healthReq = new MockHttpServletRequest("GET", "/actuator/health");
            MockHttpServletResponse healthRes = new MockHttpServletResponse();
            filter.doFilter(healthReq, healthRes, new MockFilterChain());
            assertThat(healthRes.getStatus()).isEqualTo(200);
            assertThat(healthRes.getHeader("X-RateLimit-Limit")).isNull();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
