package com.fbn.security;

import com.fbn.config.FbnProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed-window rate limiting per client IP. Uses Redis when reachable (shared across instances),
 * otherwise falls back to an in-memory window so the app keeps working without Redis.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private final StringRedisTemplate redis;
    private final FbnProperties props;
    private static final java.util.Set<String> CREDENTIAL_ENDPOINTS = java.util.Set.of(
            "/api/auth/login", "/api/auth/signup", "/api/auth/refresh", "/api/auth/forgot-password",
            "/api/auth/reset-password", "/api/auth/activate", "/api/auth/change-password");
    private final Map<String, AtomicInteger> local = new ConcurrentHashMap<>();
    private volatile long localWindow = 0;
    private volatile long redisRetryAfter = 0;

    public RateLimitFilter(StringRedisTemplate redis, FbnProperties props) {
        this.redis = redis;
        this.props = props;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/") || request.getRequestURI().equals("/api/notifications/stream");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        // The strict bucket protects credential endpoints against brute force; authenticated
        // calls such as /api/auth/me (made on every page load) use the general API bucket.
        boolean auth = CREDENTIAL_ENDPOINTS.contains(req.getRequestURI());
        int limit = auth ? props.rateLimit().authPerMinute() : props.rateLimit().apiPerMinute();
        long window = System.currentTimeMillis() / 60_000;
        String key = "rl:" + (auth ? "auth:" : "api:") + req.getRemoteAddr() + ":" + window;
        long count = increment(key, window);
        res.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        if (count > limit) {
            res.setStatus(429);
            res.setContentType("application/json");
            res.getWriter().write("{\"status\":429,\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests. Please wait a minute and try again.\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    private long increment(String key, long window) {
        if (System.currentTimeMillis() > redisRetryAfter) {
            try {
                Long v = redis.opsForValue().increment(key);
                if (v != null && v == 1L) redis.expire(key, Duration.ofSeconds(70));
                return v == null ? 0 : v;
            } catch (Exception e) {
                redisRetryAfter = System.currentTimeMillis() + 60_000;
                log.warn("Redis unavailable for rate limiting, using in-memory fallback: {}", e.getMessage());
            }
        }
        if (window != localWindow) {
            local.clear();
            localWindow = window;
        }
        return local.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
    }
}
