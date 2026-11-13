package com.internhiring.backend.dto;

import com.internhiring.backend.entity.OrderStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderResponse {
    private Long id;
    private String orderCode;
    private Long planId;
    private String planName;
    private Long amount;
    private String currency;
    private OrderStatus status;
    private String paymentMethod;
    private String transactionId;
    private LocalDateTime createdAt;
    private Instant expiresAt;
    private LocalDateTime completedAt;
}
