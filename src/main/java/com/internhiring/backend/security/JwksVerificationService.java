package com.internhiring.backend.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.config.SupabaseConfig;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import jakarta.annotation.PostConstruct;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class JwksVerificationService {

    private final SupabaseConfig supabaseConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    private final ConcurrentHashMap<String, PublicKey> keyCache = new ConcurrentHashMap<>();
    private long lastFetchTime = 0;
    private static final long CACHE_TTL_MS = 3600_000; // 1 hour

    public Claims verifyToken(String token) {
        try {
            String kid = extractKidFromToken(token);
            PublicKey publicKey = getSigningKey(kid);
            
            return Jwts.parser()
                    .verifyWith(publicKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (Exception e) {
            log.error("JWT verification failed: {}", e.getMessage());
            throw new RuntimeException("Invalid JWT token", e);
        }
    }

    private String extractKidFromToken(String token) {
        try {
            String[] parts = token.split("\\.");
            String headerJson = new String(Base64.getUrlDecoder().decode(parts[0]));
            JsonNode header = objectMapper.readTree(headerJson);
            if (header.has("kid")) {
                return header.get("kid").asText();
            }
        } catch (Exception e) {
            log.warn("Could not extract kid from token: {}", e.getMessage());
        }
        return "default";
    }

    private PublicKey getSigningKey(String kid) {
        if (System.currentTimeMillis() - lastFetchTime > CACHE_TTL_MS || keyCache.isEmpty()) {
            refreshJwks();
        }
        return keyCache.getOrDefault(kid, keyCache.values().stream().findFirst().orElseThrow());
    }

    private void refreshJwks() {
        try {
            String jwksJson = restTemplate.getForObject(supabaseConfig.getJwksUri(), String.class);
            JsonNode jwks = objectMapper.readTree(jwksJson);
            JsonNode keys = jwks.get("keys");
            
            keyCache.clear();
            for (JsonNode keyNode : keys) {
                String kid = keyNode.get("kid").asText();
                String n = keyNode.get("n").asText();
                String e = keyNode.get("e").asText();
                
                // Build RSA PublicKey from JWK components
                PublicKey publicKey = buildPublicKey(n, e);
                keyCache.put(kid, publicKey);
            }
            lastFetchTime = System.currentTimeMillis();
            log.info("JWKS refreshed successfully, {} keys loaded", keys.size());
        } catch (Exception e) {
            log.error("Failed to fetch JWKS: {}", e.getMessage());
        }
    }

    private PublicKey buildPublicKey(String n, String e) throws Exception {
        byte[] nBytes = Base64.getUrlDecoder().decode(n);
        byte[] eBytes = Base64.getUrlDecoder().decode(e);
        
        // Combine n and e into X.509 format (DER encoded RSAPublicKey)
        byte[] modulus = nBytes;
        byte[] exponent = eBytes;
        
        // Create a simple RSAPublicKeySpec and generate the key
        java.math.BigInteger bigIntN = new java.math.BigInteger(1, modulus);
        java.math.BigInteger bigIntE = new java.math.BigInteger(1, exponent);
        
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        return keyFactory.generatePublic(new java.security.spec.RSAPublicKeySpec(bigIntN, bigIntE));
    }
}
