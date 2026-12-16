package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SubscriptionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, Long> {
    List<SubscriptionPlan> findByActiveTrue();
    List<SubscriptionPlan> findByActiveTrueOrderByTargetRoleAscDurationDaysAsc();
    List<SubscriptionPlan> findByActiveTrueAndTargetRoleOrderByDurationDaysAsc(Role targetRole);
    Optional<SubscriptionPlan> findByCode(String code);
    boolean existsByCode(String code);
}
