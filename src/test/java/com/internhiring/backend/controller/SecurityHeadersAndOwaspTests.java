package com.internhiring.backend.controller;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SecurityHeadersAndOwaspTests {

    @LocalServerPort
    private int port;

    @Test
    void healthEndpointIsPublicAndReturnsUp() {
        ResponseEntity<String> response = restClient().get()
                .uri("/api/health")
                .retrieve()
                .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"UP\"");
    }

    @Test
    void attachesRequiredSecurityAndRateLimitHeaders() {
        ResponseEntity<String> response = restClient().get()
                .uri("/api/jobs")
                .header("X-Forwarded-For", "192.0.2.10")
                .retrieve()
                .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeaders().getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(response.getHeaders().getFirst("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        assertThat(response.getHeaders().getFirst("Content-Security-Policy"))
                .contains("default-src 'none'")
                .contains("frame-ancestors 'none'");
        assertThat(response.getHeaders().getFirst("Permissions-Policy"))
                .contains("geolocation=()");
        assertThat(response.getHeaders().getFirst("X-RateLimit-Limit")).isNotBlank();
    }

    @Test
    void handlesSqlInjectionPayloadSafelyInPublicJobSearch() {
        String payload = URLEncoder.encode("' OR '1'='1; DROP TABLE jobs;--", StandardCharsets.UTF_8);
        ResponseEntity<String> response = restClient().get()
                .uri("/api/jobs?keyword=" + payload)
                .header("X-Forwarded-For", "192.0.2.11")
                .retrieve()
                .toEntity(String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).startsWith("[");
    }

    @Test
    void rejectsUnauthenticatedAccessToProtectedRoleEndpoints() {
        assertProtectedEndpointDenied("/api/admin/users");
        assertProtectedEndpointDenied("/api/moderator/jobs");
        assertProtectedEndpointDenied("/api/purchases/my-orders");
    }

    private void assertProtectedEndpointDenied(String path) {
        HttpStatus status;
        try {
            restClient().get()
                    .uri(path)
                    .header("X-Forwarded-For", "192.0.2.12")
                    .retrieve()
                    .toBodilessEntity();
            status = HttpStatus.OK;
        } catch (RestClientResponseException e) {
            status = HttpStatus.valueOf(e.getStatusCode().value());
        }

        assertThat(status).isIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
    }

    private RestClient restClient() {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .build();
    }
}
