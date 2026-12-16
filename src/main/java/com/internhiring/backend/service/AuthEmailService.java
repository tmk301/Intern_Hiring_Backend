package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.config.SupabaseConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
public class AuthEmailService {

    private final SupabaseConfig supabaseConfig;
    private final EmailService emailService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate;

    @Autowired
    public AuthEmailService(SupabaseConfig supabaseConfig, EmailService emailService) {
        this(supabaseConfig, emailService, new RestTemplate());
    }

    AuthEmailService(SupabaseConfig supabaseConfig, EmailService emailService, RestTemplate restTemplate) {
        this.supabaseConfig = supabaseConfig;
        this.emailService = emailService;
        this.restTemplate = restTemplate;
    }

    public record RegisterEmailRequest(
            String email,
            String password,
            String firstName,
            String lastName,
            String phoneNumber,
            String language
    ) {}

    public record ResendSignupOtpRequest(
            String email,
            String language
    ) {}

    public record PasswordRecoveryRequest(
            String email,
            String redirectTo,
            String language
    ) {}

    public record AuthEmailResponse(
            boolean sent,
            String verificationType
    ) {}

    private record SupabaseUserLookup(String id, boolean confirmed) {}

    public AuthEmailResponse registerWithOtpEmail(RegisterEmailRequest request) {
        String email = normalizeEmail(request.email());
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid email address");
        }
        if (!StringUtils.hasText(request.password()) || request.password().length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 6 characters");
        }
        if (!emailService.isResendConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "RESEND_API_KEY is not configured");
        }

        boolean isEnglish = isEnglish(request.language());
        Map<String, Object> userData = new LinkedHashMap<>();
        userData.put("first_name", safeTrim(request.firstName()));
        userData.put("last_name", safeTrim(request.lastName()));
        userData.put("phone_number", safeTrim(request.phoneNumber()));
        userData.put("role", "CANDIDATE");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "signup");
        body.put("email", email);
        body.put("password", request.password());
        body.put("data", userData);

        JsonNode generated = callGenerateLink(body, false);
        String verificationType = "signup";

        if (generated == null) {
            // Existing user in Supabase Auth (HTTP 422): check whether already confirmed
            SupabaseUserLookup existing = findSupabaseUserByEmail(email);
            if (existing == null || existing.confirmed()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        isEnglish ? "This email is already registered." : "Email này đã được đăng ký."
                );
            }
            // Unconfirmed user from an interrupted signup attempt: update credentials & issue magiclink OTP
            updateUnconfirmedSupabaseUser(existing.id(), request.password(), userData);
            Map<String, Object> magicBody = new LinkedHashMap<>();
            magicBody.put("type", "magiclink");
            magicBody.put("email", email);
            generated = callGenerateLink(magicBody, false);
            verificationType = "magiclink";
        }

        String otp = extractEmailOtp(generated);
        String actionLink = extractActionLink(generated);
        if (!StringUtils.hasText(otp) && !StringUtils.hasText(actionLink)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Supabase did not return verification token");
        }

        String fullName = buildFullName(request.firstName(), request.lastName(), isEnglish);
        String subject = isEnglish
                ? "[InternHiring] Verify your account"
                : "[InternHiring] Xác thực tài khoản của bạn";
        String title = isEnglish
                ? "Confirm your InternHiring account"
                : "Xác thực đăng ký tài khoản";
        String intro = isEnglish
                ? "Hello " + fullName + ", thank you for signing up for InternHiring. Enter the 8-digit verification code below to activate your account:"
                : "Xin chào " + fullName + ", cảm ơn bạn đã đăng ký InternHiring. Hãy nhập mã xác thực 8 chữ số bên dưới để kích hoạt tài khoản của bạn:";
        String securityNote = isEnglish
                ? "If you did not create this account, please ignore this email. Never share your OTP code with anyone."
                : "Nếu bạn không thực hiện đăng ký này, vui lòng bỏ qua email. Không chia sẻ mã OTP cho bất kỳ ai.";

        String contentHtml = emailService.buildAuthOtpEmailHtml(intro, otp, actionLink,
                isEnglish ? "Verify Email" : "Xác thực email", securityNote);
        sendAuthEmailSafely(email, subject, title, contentHtml);

        return new AuthEmailResponse(true, verificationType);
    }

    public AuthEmailResponse resendSignupOtp(ResendSignupOtpRequest request) {
        String email = normalizeEmail(request.email());
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid email address");
        }
        if (!emailService.isResendConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "RESEND_API_KEY is not configured");
        }

        SupabaseUserLookup existing = findSupabaseUserByEmail(email);
        if (existing != null && existing.confirmed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already verified");
        }
        if (existing == null) {
            return new AuthEmailResponse(true, "magiclink");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "magiclink");
        body.put("email", email);

        JsonNode generated = callGenerateLink(body, false);
        if (generated == null) {
            return new AuthEmailResponse(true, "magiclink");
        }
        String otp = extractEmailOtp(generated);
        String actionLink = extractActionLink(generated);
        if (!StringUtils.hasText(otp) && !StringUtils.hasText(actionLink)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Supabase did not return verification token");
        }

        boolean isEnglish = isEnglish(request.language());
        String subject = isEnglish
                ? "[InternHiring] New verification code"
                : "[InternHiring] Mã xác thực mới cho tài khoản của bạn";
        String title = isEnglish
                ? "Your new verification code"
                : "Mã xác thực đăng ký mới";
        String intro = isEnglish
                ? "You requested a new verification code for your InternHiring account. Enter the 8-digit code below:"
                : "Bạn vừa yêu cầu gửi lại mã xác thực cho tài khoản InternHiring. Hãy nhập mã 8 chữ số bên dưới:";
        String securityNote = isEnglish
                ? "This code replaces any previous verification code. If you did not request it, you can safely ignore this email."
                : "Mã này thay thế các mã xác thực trước đó. Nếu bạn không yêu cầu, hãy bỏ qua email này.";

        String contentHtml = emailService.buildAuthOtpEmailHtml(intro, otp, actionLink,
                isEnglish ? "Verify Email" : "Xác thực email", securityNote);
        sendAuthEmailSafely(email, subject, title, contentHtml);

        return new AuthEmailResponse(true, "magiclink");
    }

    public AuthEmailResponse sendPasswordRecoveryOtp(PasswordRecoveryRequest request) {
        String email = normalizeEmail(request.email());
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid email address");
        }
        if (!emailService.isResendConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "RESEND_API_KEY is not configured");
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "recovery");
        body.put("email", email);
        if (StringUtils.hasText(request.redirectTo())
                && (request.redirectTo().startsWith("https://") || request.redirectTo().startsWith("http://"))) {
            body.put("redirect_to", request.redirectTo().trim());
        }

        JsonNode generated = callGenerateLink(body, false);
        // Always return success if account does not exist to prevent email enumeration
        if (generated == null) {
            return new AuthEmailResponse(true, "recovery");
        }

        String otp = extractEmailOtp(generated);
        String actionLink = extractActionLink(generated);
        if (!StringUtils.hasText(otp) && !StringUtils.hasText(actionLink)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Supabase did not return verification token");
        }

        boolean isEnglish = isEnglish(request.language());
        String subject = isEnglish
                ? "[InternHiring] Password reset code"
                : "[InternHiring] Mã đặt lại mật khẩu";
        String title = isEnglish
                ? "Reset your password"
                : "Đặt lại mật khẩu InternHiring";
        String intro = isEnglish
                ? "We received a request to reset your InternHiring password. Enter the 8-digit code below or click the button to continue:"
                : "Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản InternHiring của bạn. Hãy nhập mã 8 chữ số bên dưới hoặc nhấn nút để tiếp tục:";
        String securityNote = isEnglish
                ? "This code expires shortly for your security. If you did not request a password reset, please ignore this email — your password will remain unchanged."
                : "Vì lý do bảo mật, mã này có hiệu lực trong thời gian ngắn. Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này — mật khẩu của bạn vẫn giữ nguyên.";

        String contentHtml = emailService.buildAuthOtpEmailHtml(intro, otp, actionLink,
                isEnglish ? "Reset Password" : "Đặt lại mật khẩu", securityNote);
        sendAuthEmailSafely(email, subject, title, contentHtml);

        return new AuthEmailResponse(true, "recovery");
    }

    private void sendAuthEmailSafely(String to, String subject, String title, String contentHtml) {
        try {
            emailService.sendAuthEmail(to, subject, title, contentHtml);
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Failed to send verification email via Resend: " + e.getMessage(),
                    e
            );
        }
    }

    private String extractEmailOtp(JsonNode generated) {
        if (generated == null) {
            return "";
        }
        String topLevel = generated.path("email_otp").asText("");
        if (StringUtils.hasText(topLevel)) {
            return topLevel;
        }
        return generated.path("properties").path("email_otp").asText("");
    }

    private String extractActionLink(JsonNode generated) {
        if (generated == null) {
            return "";
        }
        String topLevel = generated.path("action_link").asText("");
        if (StringUtils.hasText(topLevel)) {
            return topLevel;
        }
        return generated.path("properties").path("action_link").asText("");
    }

    private JsonNode callGenerateLink(Map<String, Object> body, boolean conflictOn422) {
        String url = supabaseConfig.getProjectUrl() + "/auth/v1/admin/generate_link";
        HttpHeaders headers = supabaseAdminHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
            return objectMapper.readTree(response.getBody());
        } catch (HttpClientErrorException e) {
            int code = e.getStatusCode().value();
            if (conflictOn422 && code == 422) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
            }
            if (!conflictOn422 && (code == 404 || code == 422)) {
                log.info("Supabase generate_link skipped for {} (status {})", body.get("type"), code);
                return null;
            }
            log.warn("Supabase generate_link failed ({}): {}", code, e.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to generate verification link");
        } catch (Exception e) {
            log.warn("Supabase generate_link error: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to communicate with authentication service");
        }
    }

    private void updateUnconfirmedSupabaseUser(String userId, String password, Map<String, Object> userData) {
        if (!StringUtils.hasText(userId)) {
            return;
        }
        String url = supabaseConfig.getProjectUrl() + "/auth/v1/admin/users/" + userId;
        HttpHeaders headers = supabaseAdminHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> updateBody = new LinkedHashMap<>();
        updateBody.put("password", password);
        updateBody.put("user_metadata", userData);

        try {
            restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(updateBody, headers), String.class);
        } catch (Exception e) {
            log.warn("Failed to update unconfirmed Supabase user {}: {}", userId, e.getMessage());
        }
    }

    private SupabaseUserLookup findSupabaseUserByEmail(String email) {
        String url = supabaseConfig.getProjectUrl() + "/auth/v1/admin/users?page=1&per_page=1000";
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(supabaseAdminHeaders()), String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode users = root.has("users") ? root.get("users") : root;
            if (users.isArray()) {
                for (JsonNode userNode : users) {
                    if (email.equalsIgnoreCase(userNode.path("email").asText())) {
                        String id = userNode.path("id").asText("");
                        JsonNode confirmedAt = userNode.get("email_confirmed_at");
                        boolean confirmed = confirmedAt != null
                                && !confirmedAt.isNull()
                                && StringUtils.hasText(confirmedAt.asText());
                        return new SupabaseUserLookup(id, confirmed);
                    }
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("Failed to query Supabase users for {}: {}", email, e.getMessage());
            return null;
        }
    }

    private HttpHeaders supabaseAdminHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + supabaseConfig.getServiceRoleKey());
        headers.set("apikey", supabaseConfig.getAnonKey());
        return headers;
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean isEnglish(String language) {
        return language != null && language.trim().toLowerCase().startsWith("en");
    }

    private String buildFullName(String firstName, String lastName, boolean isEnglish) {
        String full = (safeTrim(lastName) + " " + safeTrim(firstName)).trim();
        if (StringUtils.hasText(full)) {
            return full;
        }
        return isEnglish ? "there" : "bạn";
    }
}
