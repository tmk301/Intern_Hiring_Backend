package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateStripeSessionRequest {
    @NotNull(message = "Plan ID là bắt buộc")
    private Long planId;

    private String successUrl;
    private String cancelUrl;
}
