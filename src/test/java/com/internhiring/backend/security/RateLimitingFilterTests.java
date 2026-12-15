package com.internhiring.backend.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class RateLimitingFilterTests {

    @Test
    void returns429WithRetryAfterWhenLimitExceededAndResetsAfterWindow() throws Exception {
        MutableClock clock = new MutableClock(1_700_000_000_000L);
        RateLimitingFilter filter = new RateLimitingFilter(true, 60, 2, 2, 5, clock);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = request("GET", "/api/auth/me", "203.0.113.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilterInternal(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader("X-RateLimit-Limit")).isEqualTo("2");
            assertThat(res.getHeader("X-RateLimit-Remaining")).isEqualTo(String.valueOf(1 - i));
        }

        MockHttpServletRequest blockedReq = request("GET", "/api/auth/me", "203.0.113.10");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilterInternal(blockedReq, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedRes.getHeader("X-RateLimit-Remaining")).isEqualTo("0");
        assertThat(blockedRes.getContentAsString()).contains("Too Many Requests");
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        // Another IP is unaffected
        MockHttpServletRequest otherIpReq = request("GET", "/api/auth/me", "203.0.113.11");
        MockHttpServletResponse otherIpRes = new MockHttpServletResponse();
        filter.doFilterInternal(otherIpReq, otherIpRes, chain);
        assertThat(otherIpRes.getStatus()).isEqualTo(200);

        // After 60 seconds, original IP can make requests again
        clock.advanceMillis(60_000L);
        MockHttpServletRequest afterResetReq = request("GET", "/api/auth/me", "203.0.113.10");
        MockHttpServletResponse afterResetRes = new MockHttpServletResponse();
        filter.doFilterInternal(afterResetReq, afterResetRes, chain);
        assertThat(afterResetRes.getStatus()).isEqualTo(200);
        assertThat(afterResetRes.getHeader("X-RateLimit-Remaining")).isEqualTo("1");
    }

    @Test
    void exemptsStripeWebhookHealthAndOptionsRequests() throws Exception {
        MutableClock clock = new MutableClock(1_700_000_000_000L);
        RateLimitingFilter filter = new RateLimitingFilter(true, 60, 1, 1, 1, clock);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 5; i++) {
            MockHttpServletResponse webhookRes = new MockHttpServletResponse();
            filter.doFilterInternal(request("POST", "/api/purchases/stripe/webhook", "198.51.100.1"), webhookRes, chain);
            assertThat(webhookRes.getStatus()).isEqualTo(200);

            MockHttpServletResponse healthRes = new MockHttpServletResponse();
            filter.doFilterInternal(request("GET", "/api/health", "198.51.100.1"), healthRes, chain);
            assertThat(healthRes.getStatus()).isEqualTo(200);

            MockHttpServletResponse optionsRes = new MockHttpServletResponse();
            filter.doFilterInternal(request("OPTIONS", "/api/jobs", "198.51.100.1"), optionsRes, chain);
            assertThat(optionsRes.getStatus()).isEqualTo(200);
        }

        verify(chain, times(15)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void isolatesPurchaseTierFromGeneralApiTier() throws Exception {
        MutableClock clock = new MutableClock(1_700_000_000_000L);
        RateLimitingFilter filter = new RateLimitingFilter(true, 60, 1, 1, 3, clock);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletResponse firstPurchase = new MockHttpServletResponse();
        filter.doFilterInternal(request("POST", "/api/purchases/checkout", "198.51.100.5"), firstPurchase, chain);
        assertThat(firstPurchase.getStatus()).isEqualTo(200);

        MockHttpServletResponse secondPurchase = new MockHttpServletResponse();
        filter.doFilterInternal(request("POST", "/api/purchases/checkout", "198.51.100.5"), secondPurchase, chain);
        assertThat(secondPurchase.getStatus()).isEqualTo(429);

        MockHttpServletResponse generalApi = new MockHttpServletResponse();
        filter.doFilterInternal(request("GET", "/api/jobs", "198.51.100.5"), generalApi, chain);
        assertThat(generalApi.getStatus()).isEqualTo(200);
        assertThat(generalApi.getHeader("X-RateLimit-Limit")).isEqualTo("3");
    }

    @Test
    void enforcesMicroTaskSubmitTierAndIsolatesSnapshotAutosaveBucket() throws Exception {
        MutableClock clock = new MutableClock(1_700_000_000_000L);
        RateLimitingFilter filter = new RateLimitingFilter(true, 60, 5, 5, 10, 2, clock);
        FilterChain chain = mock(FilterChain.class);
        String clientIp = "198.51.100.42";

        for (int i = 0; i < 2; i++) {
            MockHttpServletResponse submitRes = new MockHttpServletResponse();
            filter.doFilterInternal(request("POST", "/api/candidates/jobs/42/micro-task/submit", clientIp), submitRes, chain);
            assertThat(submitRes.getStatus()).isEqualTo(200);
            assertThat(submitRes.getHeader("X-RateLimit-Limit")).isEqualTo("2");
            assertThat(submitRes.getHeader("X-RateLimit-Remaining")).isEqualTo(String.valueOf(1 - i));
        }

        MockHttpServletResponse blockedSubmit = new MockHttpServletResponse();
        filter.doFilterInternal(request("POST", "/api/candidates/jobs/42/micro-task/submit", clientIp), blockedSubmit, chain);
        assertThat(blockedSubmit.getStatus()).isEqualTo(429);
        assertThat(blockedSubmit.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedSubmit.getHeader("X-RateLimit-Remaining")).isEqualTo("0");
        assertThat(blockedSubmit.getContentAsString()).contains("Too Many Requests");

        // Snapshot autosave must stay on the isolated API bucket (limit 10) even when submit is throttled
        MockHttpServletResponse snapshotRes = new MockHttpServletResponse();
        filter.doFilterInternal(request("POST", "/api/candidates/jobs/42/micro-task/snapshots", clientIp), snapshotRes, chain);
        assertThat(snapshotRes.getStatus()).isEqualTo(200);
        assertThat(snapshotRes.getHeader("X-RateLimit-Limit")).isEqualTo("10");
        assertThat(snapshotRes.getHeader("X-RateLimit-Remaining")).isEqualTo("9");

        verify(chain, times(3)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private static MockHttpServletRequest request(String method, String path, String forwardedIp) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setServletPath(path);
        req.addHeader("X-Forwarded-For", forwardedIp + ", 10.0.0.1");
        return req;
    }

    private static final class MutableClock extends Clock {
        private final AtomicLong epochMillis;

        private MutableClock(long initialMillis) {
            this.epochMillis = new AtomicLong(initialMillis);
        }

        private void advanceMillis(long delta) {
            epochMillis.addAndGet(delta);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(epochMillis.get());
        }
    }
}
