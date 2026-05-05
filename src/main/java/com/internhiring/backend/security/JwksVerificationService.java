package com.internhiring.backend.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.config.SupabaseConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class JwksVerificationService {

    private final SupabaseConfig supabaseConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    public Claims verifyToken(String token) {
        try {
            // Use Supabase /auth/v1/user endpoint to verify the token
            // This is safer than local verification because it checks if the token is revoked
            // and doesn't require hardcoding the HS256 JWT secret or managing JWKS.
            String url = "https://" + supabaseConfig.getProjectRef() + ".supabase.co/auth/v1/user";

            HttpHeaders headers = new HttpHeaders();
            headers.set("Authorization", "Bearer " + token);
            headers.set("apikey", supabaseConfig.getAnonKey());

            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, entity, String.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode userNode = objectMapper.readTree(response.getBody());
                String id = userNode.get("id").asText();
                String email = userNode.has("email") ? userNode.get("email").asText() : null;

                JsonNode userMetadata = userNode.get("user_metadata");
                String firstName = userMetadata != null && userMetadata.has("first_name") ? userMetadata.get("first_name").asText() : null;
                String lastName = userMetadata != null && userMetadata.has("last_name") ? userMetadata.get("last_name").asText() : null;
                String phoneNumber = userMetadata != null && userMetadata.has("phone_number") ? userMetadata.get("phone_number").asText() : null;

                // Create a fake Claims object to maintain compatibility with existing code
                return Jwts.claims()
                        .subject(id)
                        .add("email", email)
                        .add("firstName", firstName)
                        .add("lastName", lastName)
                        .add("phoneNumber", phoneNumber)
                        .build();
            } else {
                throw new RuntimeException("Supabase returned non-2xx status");
            }
        } catch (Exception e) {
            log.error("JWT verification via Supabase API failed: {}", e.getMessage());
            throw new RuntimeException("Invalid JWT token", e);
        }
    }
}
