package com.internhiring.backend.service;

import com.internhiring.backend.dto.SubscriptionPlanResponse;
import com.internhiring.backend.entity.BillingCycle;
import com.internhiring.backend.entity.Role;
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
        deactivateIfPresent("MEMBER_MONTHLY");
        deactivateIfPresent("MEMBER_YEARLY");

        upsertPlan(
                "CANDIDATE_MONTHLY",
                "Gói Hội viên Tháng",
                "Gói 30 ngày cho Ứng viên/Thực tập sinh: 10 CV, không giới hạn Verified Work Proof, Mock Viva luyện tập thử và AI Fit Check theo từng tin tuyển dụng.",
                30_000L,
                BillingCycle.MONTHLY,
                30,
                Role.CANDIDATE
        );
        upsertPlan(
                "CANDIDATE_6M",
                "Gói Hội viên 6 Tháng (Mua 5 tặng 1)",
                "Gói 180 ngày tiết kiệm 17% (mua 5 tặng 1) đồng hành trọn mùa tìm thực tập cùng đầy đủ đặc quyền AI & Blind Passport.",
                150_000L,
                BillingCycle.SEMI_ANNUAL,
                180,
                Role.CANDIDATE
        );
        upsertPlan(
                "PARTNER_6M",
                "Gói Đối tác Doanh nghiệp 6 Tháng",
                "Gói 180 ngày cho Doanh nghiệp: đăng tin không giới hạn, AI Co-Pilot & AI Micro-Task không giới hạn, so sánh ứng viên song song và kho mẫu Rubric.",
                1_490_000L,
                BillingCycle.SEMI_ANNUAL,
                180,
                Role.RECRUITER
        );
        upsertPlan(
                "PARTNER_YEARLY",
                "Gói Đối tác Doanh nghiệp Năm",
                "Gói 365 ngày tiết kiệm 16% cho Doanh nghiệp tuyển dụng dài hạn quanh năm với đầy đủ bộ công cụ Hiring Studio & Blind Cockpit.",
                2_490_000L,
                BillingCycle.YEARLY,
                365,
                Role.RECRUITER
        );
    }

    private void deactivateIfPresent(String code) {
        subscriptionPlanRepository.findByCode(code).ifPresent(plan -> {
            if (plan.isActive()) {
                plan.setActive(false);
                subscriptionPlanRepository.save(plan);
            }
        });
    }

    private void upsertPlan(
            String code,
            String name,
            String description,
            long price,
            BillingCycle billingCycle,
            int durationDays,
            Role targetRole) {
        SubscriptionPlan plan = subscriptionPlanRepository.findByCode(code).orElseGet(SubscriptionPlan::new);
        plan.setCode(code);
        plan.setName(name);
        plan.setDescription(description);
        plan.setPrice(price);
        plan.setBillingCycle(billingCycle);
        plan.setDurationDays(durationDays);
        plan.setTargetRole(targetRole);
        plan.setActive(true);
        subscriptionPlanRepository.save(plan);
    }

    public List<SubscriptionPlanResponse> getActivePlans() {
        return getActivePlans(null);
    }

    public List<SubscriptionPlanResponse> getActivePlans(Role targetRole) {
        List<SubscriptionPlan> plans = targetRole != null
                ? subscriptionPlanRepository.findByActiveTrueAndTargetRoleOrderByDurationDaysAsc(targetRole)
                : subscriptionPlanRepository.findByActiveTrueOrderByTargetRoleAscDurationDaysAsc();
        return plans.stream()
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
                .targetRole(plan.getTargetRole() != null ? plan.getTargetRole() : Role.CANDIDATE)
                .build();
    }
}
