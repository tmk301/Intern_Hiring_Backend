package com.internhiring.backend.controller;

import com.internhiring.backend.entity.User;
import com.internhiring.backend.security.SupabaseTokenVerificationService;
import com.internhiring.backend.service.AuthEmailService;
import com.internhiring.backend.service.SupabaseUserSyncService;
import com.internhiring.backend.service.UserService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final SupabaseTokenVerificationService tokenVerificationService;
    private final SupabaseUserSyncService supabaseUserSyncService;
    private final UserService userService;
    private final AuthEmailService authEmailService;

    @PostMapping("/register")
    public ResponseEntity<AuthEmailService.AuthEmailResponse> registerWithOtpEmail(
            @RequestBody AuthEmailService.RegisterEmailRequest request
    ) {
        return ResponseEntity.ok(authEmailService.registerWithOtpEmail(request));
    }

    @PostMapping("/register/resend")
    public ResponseEntity<AuthEmailService.AuthEmailResponse> resendSignupOtp(
            @RequestBody AuthEmailService.ResendSignupOtpRequest request
    ) {
        return ResponseEntity.ok(authEmailService.resendSignupOtp(request));
    }

    @PostMapping("/password-recovery")
    public ResponseEntity<AuthEmailService.AuthEmailResponse> requestPasswordRecovery(
            @RequestBody AuthEmailService.PasswordRecoveryRequest request
    ) {
        return ResponseEntity.ok(authEmailService.sendPasswordRecoveryOtp(request));
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(@RequestHeader(value = "Authorization", required = false) String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return ResponseEntity.status(401).body(Map.of("error", "Authorization header required"));
        }

        String token = authHeader.substring(7);
        try {
            Claims claims = tokenVerificationService.verifyToken(token);
            String supabaseIdStr = claims.getSubject();
            String email = claims.get("email", String.class);
            UUID supabaseId = UUID.fromString(supabaseIdStr);

            // Try to get user from local DB
            User user = userService.getUserBySupabaseId(supabaseId)
                    .orElseGet(() -> supabaseUserSyncService.syncUserFromSupabase(claims));

            return ResponseEntity.ok(userService.mapToUserResponse(user));
        } catch (Exception e) {
            log.error("Failed to get current user: {}", e.getMessage());
            return ResponseEntity.status(401).body(Map.of("error", "Invalid token"));
        }
    }
}
