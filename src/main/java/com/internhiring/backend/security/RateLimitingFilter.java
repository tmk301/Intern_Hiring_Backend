package com.internhiring.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitingFilter extends OncePerRequestFilter {

    private static final int MAX_BUCKETS = 10_000;
    private static final int DEFAULT_MICRO_TASK_SUBMIT_MAX_REQUESTS = 10;

    private final boolean enabled;
    private final long windowMillis;
    private final int authMaxRequests;
    private final int purchaseMaxRequests;
    private final int apiMaxRequests;
    private final int microTaskSubmitMaxRequests;
    private final Clock clock;
    private final ConcurrentHashMap<String, WindowCounter> buckets = new ConcurrentHashMap<>();

    @Value("${app.test-mode:false}")
    private boolean testMode;

    @Autowired
    public RateLimitingFilter(
            @Value("${security.rate-limit.enabled:true}") boolean enabled,
            @Value("${security.rate-limit.window-seconds:60}") long windowSeconds,
            @Value("${security.rate-limit.auth-max-requests:30}") int authMaxRequests,
            @Value("${security.rate-limit.purchase-max-requests:20}") int purchaseMaxRequests,
            @Value("${security.rate-limit.api-max-requests:120}") int apiMaxRequests,
            @Value("${security.rate-limit.micro-task-submit-max-requests:10}") int microTaskSubmitMaxRequests) {
        this(enabled, windowSeconds, authMaxRequests, purchaseMaxRequests, apiMaxRequests,
                microTaskSubmitMaxRequests, Clock.systemUTC());
    }

    RateLimitingFilter(
            boolean enabled,
            long windowSeconds,
            int authMaxRequests,
            int purchaseMaxRequests,
            int apiMaxRequests,
            Clock clock) {
        this(enabled, windowSeconds, authMaxRequests, purchaseMaxRequests, apiMaxRequests,
                DEFAULT_MICRO_TASK_SUBMIT_MAX_REQUESTS, clock);
    }

    RateLimitingFilter(
            boolean enabled,
            long windowSeconds,
            int authMaxRequests,
            int purchaseMaxRequests,
            int apiMaxRequests,
            int microTaskSubmitMaxRequests,
            Clock clock) {
        this.enabled = enabled;
        this.windowMillis = Math.max(1L, windowSeconds) * 1000L;
        this.authMaxRequests = Math.max(1, authMaxRequests);
        this.purchaseMaxRequests = Math.max(1, purchaseMaxRequests);
        this.apiMaxRequests = Math.max(1, apiMaxRequests);
        this.microTaskSubmitMaxRequests = Math.max(1, microTaskSubmitMaxRequests);
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!enabled || isExempt(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getServletPath();
        BucketTier tier = resolveTier(path);
        int limit = limitFor(tier);
        String key = tier.name() + ":" + resolveClientIp(request);
        long now = clock.millis();

        trimBucketsIfNeeded(now);

        WindowCounter counter = buckets.computeIfAbsent(key, ignored -> new WindowCounter(now));
        RateLimitDecision decision = counter.tryConsume(now, windowMillis, limit);

        response.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));

        if (!decision.allowed() && !testMode) {
            long retryAfterSeconds = Math.max(1L, (decision.resetAtMillis() - now + 999L) / 1000L);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"error\":\"Too Many Requests\",\"message\":\"Rate limit exceeded. Please retry later.\"}");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isExempt(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getServletPath();
        return "/api/health".equals(path) || "/api/purchases/stripe/webhook".equals(path);
    }

    private BucketTier resolveTier(String path) {
        if (path != null && path.startsWith("/api/auth/")) {
            return BucketTier.AUTH;
        }
        if (path != null && path.startsWith("/api/purchases/")) {
            return BucketTier.PURCHASE;
        }
        if (path != null
                && path.startsWith("/api/candidates/jobs/")
                && path.endsWith("/micro-task/submit")) {
            return BucketTier.MICRO_TASK_SUBMIT;
        }
        return BucketTier.API;
    }

    private int limitFor(BucketTier tier) {
        return switch (tier) {
            case AUTH -> authMaxRequests;
            case PURCHASE -> purchaseMaxRequests;
            case MICRO_TASK_SUBMIT -> microTaskSubmitMaxRequests;
            case API -> apiMaxRequests;
        };
    }

    String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isBlank()) {
                return first;
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "unknown" : remoteAddr;
    }

    private void trimBucketsIfNeeded(long now) {
        if (buckets.size() < MAX_BUCKETS) {
            return;
        }
        buckets.entrySet().removeIf(entry -> entry.getValue().isExpired(now, windowMillis));
        if (buckets.size() >= MAX_BUCKETS) {
            buckets.clear();
        }
    }

    void resetBuckets() {
        buckets.clear();
    }

    private enum BucketTier {
        AUTH,
        PURCHASE,
        MICRO_TASK_SUBMIT,
        API
    }

    private record RateLimitDecision(boolean allowed, int remaining, long resetAtMillis) {}

    private static final class WindowCounter {
        private long windowStartMillis;
        private int count;

        private WindowCounter(long now) {
            this.windowStartMillis = now;
            this.count = 0;
        }

        private synchronized RateLimitDecision tryConsume(long now, long windowMillis, int limit) {
            if (now - windowStartMillis >= windowMillis) {
                windowStartMillis = now;
                count = 0;
            }
            if (count >= limit) {
                return new RateLimitDecision(false, 0, windowStartMillis + windowMillis);
            }
            count++;
            return new RateLimitDecision(true, Math.max(0, limit - count), windowStartMillis + windowMillis);
        }

        private synchronized boolean isExpired(long now, long windowMillis) {
            return now - windowStartMillis >= windowMillis;
        }
    }
}
