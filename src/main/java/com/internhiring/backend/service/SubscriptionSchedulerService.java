package com.internhiring.backend.service;

import com.internhiring.backend.entity.SubscriptionStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.UserSubscription;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.UserSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubscriptionSchedulerService {

    private final UserSubscriptionRepository userSubscriptionRepository;
    private final UserRepository userRepository;
    private final com.internhiring.backend.repository.OrderRepository orderRepository;

    @Scheduled(fixedRate = 60000) // Every minute
    @Transactional
    public void expireOldPendingOrders() {
        LocalDateTime expirationThreshold = LocalDateTime.now().minusMinutes(15);
        java.util.List<com.internhiring.backend.entity.Order> oldPending = orderRepository.findAllByStatusAndCreatedAtBefore(
                com.internhiring.backend.entity.OrderStatus.PENDING, expirationThreshold);

        if (oldPending.isEmpty()) {
            return;
        }

        log.info("Auto-expiring {} pending orders older than 15 minutes", oldPending.size());
        for (com.internhiring.backend.entity.Order order : oldPending) {
            order.setStatus(com.internhiring.backend.entity.OrderStatus.EXPIRED);
            order.setCompletedAt(LocalDateTime.now());
            orderRepository.save(order);
        }
    }

    @Scheduled(cron = "0 0 * * * *") // Every hour
    @Transactional
    public void deactivateExpiredSubscriptions() {
        LocalDateTime now = LocalDateTime.now();
        List<UserSubscription> expiredSubs = userSubscriptionRepository.findAllByStatusAndEndDateBefore(SubscriptionStatus.ACTIVE, now);

        if (expiredSubs.isEmpty()) {
            return;
        }

        log.info("Found {} expired subscriptions to process", expiredSubs.size());

        for (UserSubscription sub : expiredSubs) {
            sub.setStatus(SubscriptionStatus.EXPIRED);
            userSubscriptionRepository.save(sub);

            User user = sub.getUser();
            boolean hasOtherActive = userSubscriptionRepository
                    .findTopByUserIdAndStatusOrderByEndDateDesc(user.getId(), SubscriptionStatus.ACTIVE)
                    .map(s -> s.getEndDate().isAfter(now))
                    .orElse(false);

            if (!hasOtherActive) {
                user.setMember(false);
                userRepository.save(user);
                log.info("User {} membership expired and deactivated", user.getEmail());
            }
        }
    }
}
