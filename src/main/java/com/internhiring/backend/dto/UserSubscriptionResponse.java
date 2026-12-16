package com.internhiring.backend.dto;

import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SubscriptionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserSubscriptionResponse {
    private Long id;
    private String planCode;
    private String planName;
    private String billingCycle;
    private Role targetRole;
    private LocalDateTime startDate;
    private LocalDateTime endDate;
    private SubscriptionStatus status;
    private boolean active;
}
