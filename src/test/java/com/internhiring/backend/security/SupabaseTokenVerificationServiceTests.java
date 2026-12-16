package com.internhiring.backend.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SupabaseTokenVerificationServiceTests {

    @Test
    void tokenCacheKeyHashesRawJwtInsteadOfStoringRawToken() {
        SupabaseTokenVerificationService service = new SupabaseTokenVerificationService(null);
        String rawToken = String.join(".", "sample-header", "sample-payload", "sample-signature");

        String key = service.cacheKey(rawToken);

        assertThat(key).isNotEqualTo(rawToken);
        assertThat(key).hasSize(64);
        assertThat(key).doesNotContain("sample-payload");
        assertThat(service.cacheKey(rawToken)).isEqualTo(key);
    }
}
