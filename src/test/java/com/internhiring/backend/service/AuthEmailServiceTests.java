package com.internhiring.backend.service;

import com.internhiring.backend.config.SupabaseConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthEmailServiceTests {

    private SupabaseConfig supabaseConfig;
    private EmailService emailService;
    private RestTemplate restTemplate;
    private AuthEmailService authEmailService;

    @BeforeEach
    void setUp() {
        supabaseConfig = new SupabaseConfig();
        supabaseConfig.setProjectRef("testproj");
        supabaseConfig.setAnonKey("anon-key");
        supabaseConfig.setServiceRoleKey("service-role-key");

        emailService = mock(EmailService.class);
        when(emailService.isResendConfigured()).thenReturn(true);
        when(emailService.buildAuthOtpEmailHtml(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("<html>otp</html>");

        restTemplate = mock(RestTemplate.class);
        authEmailService = new AuthEmailService(supabaseConfig, emailService, restTemplate);
    }

    @Test
    void registerWithOtpEmailParsesFlatGoTrueGenerateLinkResponse() {
        String flatJson = """
                {
                  "id": "u-123",
                  "email": "student@example.com",
                  "email_otp": "87654321",
                  "action_link": "https://testproj.supabase.co/auth/v1/verify?token=abc&type=signup",
                  "verification_type": "signup"
                }
                """;
        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/generate_link"),
                eq(HttpMethod.POST),
                any(HttpEntity.class),
                eq(String.class)
        )).thenReturn(ResponseEntity.ok(flatJson));

        AuthEmailService.AuthEmailResponse response = authEmailService.registerWithOtpEmail(
                new AuthEmailService.RegisterEmailRequest(
                        "student@example.com", "secret123", "Khuê", "Trương", "0901234567", "vi"
                )
        );

        assertThat(response.sent()).isTrue();
        assertThat(response.verificationType()).isEqualTo("signup");
        verify(emailService).buildAuthOtpEmailHtml(
                contains("Trương Khuê"),
                eq("87654321"),
                eq("https://testproj.supabase.co/auth/v1/verify?token=abc&type=signup"),
                eq("Xác thực email"),
                anyString()
        );
        verify(emailService).sendAuthEmail(
                eq("student@example.com"),
                contains("Xác thực"),
                anyString(),
                eq("<html>otp</html>")
        );
    }

    @Test
    void registerWithOtpEmailRecoversUnconfirmedExistingUserWithMagicLink() {
        HttpClientErrorException unprocessable = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_CONTENT, "Unprocessable Content", null,
                "{\"msg\":\"User already registered\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        String magicLinkJson = """
                {
                  "id": "u-existing",
                  "email": "retry@example.com",
                  "email_otp": "11223344",
                  "action_link": "https://testproj.supabase.co/auth/v1/verify?token=xyz&type=magiclink"
                }
                """;
        String usersListJson = """
                {
                  "users": [
                    { "id": "u-existing", "email": "retry@example.com", "email_confirmed_at": null }
                  ]
                }
                """;

        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/generate_link"),
                eq(HttpMethod.POST),
                any(HttpEntity.class),
                eq(String.class)
        )).thenThrow(unprocessable).thenReturn(ResponseEntity.ok(magicLinkJson));

        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/users?page=1&per_page=1000"),
                eq(HttpMethod.GET),
                any(HttpEntity.class),
                eq(String.class)
        )).thenReturn(ResponseEntity.ok(usersListJson));

        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/users/u-existing"),
                eq(HttpMethod.PUT),
                any(HttpEntity.class),
                eq(String.class)
        )).thenReturn(ResponseEntity.ok("{}"));

        AuthEmailService.AuthEmailResponse response = authEmailService.registerWithOtpEmail(
                new AuthEmailService.RegisterEmailRequest(
                        "retry@example.com", "newpass123", "Khuê", "Trương", "0901234567", "vi"
                )
        );

        assertThat(response.sent()).isTrue();
        assertThat(response.verificationType()).isEqualTo("magiclink");
        verify(restTemplate).exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/users/u-existing"),
                eq(HttpMethod.PUT),
                any(HttpEntity.class),
                eq(String.class)
        );
        verify(emailService).sendAuthEmail(eq("retry@example.com"), anyString(), anyString(), eq("<html>otp</html>"));
    }

    @Test
    void registerWithOtpEmailThrowsConflictForAlreadyConfirmedUser() {
        HttpClientErrorException unprocessable = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_CONTENT, "Unprocessable Content", null,
                "{\"msg\":\"User already registered\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        String usersListJson = """
                {
                  "users": [
                    { "id": "u-confirmed", "email": "done@example.com", "email_confirmed_at": "2026-12-15T08:00:00Z" }
                  ]
                }
                """;

        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/generate_link"),
                eq(HttpMethod.POST),
                any(HttpEntity.class),
                eq(String.class)
        )).thenThrow(unprocessable);

        when(restTemplate.exchange(
                eq("https://testproj.supabase.co/auth/v1/admin/users?page=1&per_page=1000"),
                eq(HttpMethod.GET),
                any(HttpEntity.class),
                eq(String.class)
        )).thenReturn(ResponseEntity.ok(usersListJson));

        assertThatThrownBy(() -> authEmailService.registerWithOtpEmail(
                new AuthEmailService.RegisterEmailRequest(
                        "done@example.com", "secret123", "A", "B", "", "vi"
                )
        ))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409 CONFLICT");
    }
}
