package com.internhiring.backend.repository;

import com.internhiring.backend.entity.SubscriptionStatus;
import com.internhiring.backend.entity.UserSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserSubscriptionRepository extends JpaRepository<UserSubscription, Long> {
    Optional<UserSubscription> findTopByUserIdAndStatusOrderByEndDateDesc(Long userId, SubscriptionStatus status);
    List<UserSubscription> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<UserSubscription> findAllByStatusAndEndDateBefore(SubscriptionStatus status, LocalDateTime dateTime);
}
