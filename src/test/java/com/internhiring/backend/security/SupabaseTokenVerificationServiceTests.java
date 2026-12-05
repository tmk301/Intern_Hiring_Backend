package com.internhiring.backend.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SupabaseTokenVerificationServiceTests {

    @Test
    void tokenCacheKeyHashesRawJwtInsteadOfStoringRawToken() {
        SupabaseTokenVerificationService service = new SupabaseTokenVerificationService(null);
        String rawToken = "eyJhbGciOiJIUzI1NiJ9.secret.payload";

        String key = service.cacheKey(rawToken);

        assertThat(key).isNotEqualTo(rawToken);
        assertThat(key).hasSize(64);
        assertThat(key).doesNotContain("secret");
        assertThat(service.cacheKey(rawToken)).isEqualTo(key);
    }
}
