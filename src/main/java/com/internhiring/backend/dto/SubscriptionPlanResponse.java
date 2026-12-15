package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BillingCycle;
import com.internhiring.backend.entity.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubscriptionPlanResponse {
    private Long id;
    private String code;
    private String name;
    private String description;
    private Long price;
    private BillingCycle billingCycle;
    private Integer durationDays;
    private Role targetRole;
}
