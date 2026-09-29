package com.internhiring.backend.service;

import com.internhiring.backend.dto.SubscriptionPlanResponse;
import com.internhiring.backend.entity.BillingCycle;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.repository.SubscriptionPlanRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubscriptionPlanService {

    private final SubscriptionPlanRepository subscriptionPlanRepository;

    @PostConstruct
    @Transactional
    public void seedDefaultPlans() {
        if (!subscriptionPlanRepository.existsByCode("MEMBER_MONTHLY")) {
            SubscriptionPlan monthly = SubscriptionPlan.builder()
                    .code("MEMBER_MONTHLY")
                    .name("Gói Thành Viên Tháng")
                    .description("Gói thành viên chuẩn 30 ngày với huy hiệu Member cao cấp và các ưu đãi hệ thống.")
                    .price(99000L)
                    .billingCycle(BillingCycle.MONTHLY)
                    .durationDays(30)
                    .active(true)
                    .build();
            subscriptionPlanRepository.save(monthly);
            log.info("Seeded MEMBER_MONTHLY subscription plan");
        }

        if (!subscriptionPlanRepository.existsByCode("MEMBER_YEARLY")) {
            SubscriptionPlan yearly = SubscriptionPlan.builder()
                    .code("MEMBER_YEARLY")
                    .name("Gói Thành Viên Năm")
                    .description("Gói thành viên trọn năm 365 ngày với mức giá ưu đãi tiết kiệm gần 20%.")
                    .price(990000L)
                    .billingCycle(BillingCycle.YEARLY)
                    .durationDays(365)
                    .active(true)
                    .build();
            subscriptionPlanRepository.save(yearly);
            log.info("Seeded MEMBER_YEARLY subscription plan");
        }
    }

    public List<SubscriptionPlanResponse> getActivePlans() {
        return subscriptionPlanRepository.findByActiveTrue().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public SubscriptionPlan getPlanById(Long id) {
        return subscriptionPlanRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Subscription plan not found with id: " + id));
    }

    public SubscriptionPlanResponse mapToResponse(SubscriptionPlan plan) {
        return SubscriptionPlanResponse.builder()
                .id(plan.getId())
                .code(plan.getCode())
                .name(plan.getName())
                .description(plan.getDescription())
                .price(plan.getPrice())
                .billingCycle(plan.getBillingCycle())
                .durationDays(plan.getDurationDays())
                .build();
    }
}
