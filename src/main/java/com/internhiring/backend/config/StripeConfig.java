package com.internhiring.backend.config;

import com.stripe.Stripe;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@Slf4j
@Getter
public class StripeConfig {

    @Value("${stripe.public-key:}")
    private String publicKey;

    @Value("${stripe.secret-key:}")
    private String secretKey;

    @Value("${stripe.webhook-secret:}")
    private String webhookSecret;

    @Value("${stripe.currency:vnd}")
    private String currency;

    @Value("${stripe.default-return-url:http://localhost:5173/purchase}")
    private String defaultReturnUrl;

    @Value("${cors.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private List<String> allowedOrigins;

    @Value("${cors.allowed-origin-patterns:https://*.onrender.com,https://*.vercel.app,https://*.netlify.app}")
    private List<String> allowedOriginPatterns;

    @PostConstruct
    public void init() {
        if (secretKey != null && !secretKey.isBlank()) {
            Stripe.apiKey = secretKey;
            log.info("Stripe API initialized successfully.");
        } else {
            log.warn("Stripe secret key is not configured.");
        }
    }
}
