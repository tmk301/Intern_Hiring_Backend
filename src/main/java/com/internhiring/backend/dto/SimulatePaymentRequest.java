package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SimulatePaymentRequest {
    @NotBlank(message = "orderCode is required")
    private String orderCode;

    private boolean success = true;
}
