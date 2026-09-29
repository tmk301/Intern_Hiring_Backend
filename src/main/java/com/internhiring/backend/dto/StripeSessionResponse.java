package com.internhiring.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StripeSessionResponse {
    private String sessionId;
    private String checkoutUrl;
    private String orderCode;
    private Long amount;
    private String currency;
    private String publishableKey;
}
