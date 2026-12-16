package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerifyStripeSessionRequest {
    @NotBlank(message = "Session ID là bắt buộc")
    private String sessionId;
}
