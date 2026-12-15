package com.internhiring.backend.service;

import com.internhiring.backend.entity.AiStudioUsageLog;
import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.Notification;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.ProcessedWebhookEvent;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.repository.AiStudioUsageLogRepository;
import com.internhiring.backend.repository.NotificationRepository;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.ProcessedWebhookEventRepository;
import com.internhiring.backend.repository.SubscriptionPlanRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DatabaseHousekeepingServiceTest {

    @Autowired private DatabaseHousekeepingService housekeepingService;
    @Autowired private UserRepository userRepository;
    @Autowired private SubscriptionPlanRepository planRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private ProcessedWebhookEventRepository webhookEventRepository;
    @Autowired private WorkAuthenticityProofRepository proofRepository;
    @Autowired private AiStudioUsageLogRepository aiUsageLogRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;

    @Test
    void deletesExpiredHousekeepingDataWhilePreservingActiveRecords() {
        User user = new User();
        user.setEmail("hk_" + UUID.randomUUID().toString().substring(0, 6) + "@example.com");
        user.setRole(Role.CANDIDATE);
        user = userRepository.saveAndFlush(user);

        SubscriptionPlan plan = planRepository.findByActiveTrue().get(0);

        Order staleExpiredOrder = orderRepository.saveAndFlush(Order.builder()
                .orderCode("ORD-OLD-" + UUID.randomUUID().toString().substring(0, 6))
                .user(user).plan(plan).amount(30_000L).currency("VND")
                .status(OrderStatus.EXPIRED).paymentMethod("STRIPE").build());
        Order completedOldOrder = orderRepository.saveAndFlush(Order.builder()
                .orderCode("ORD-COMP-" + UUID.randomUUID().toString().substring(0, 6))
                .user(user).plan(plan).amount(30_000L).currency("VND")
                .status(OrderStatus.COMPLETED).paymentMethod("STRIPE").build());

        Notification oldReadNotif = new Notification();
        oldReadNotif.setUser(user);
        oldReadNotif.setTitle("Old read");
        oldReadNotif.setRead(true);
        oldReadNotif = notificationRepository.saveAndFlush(oldReadNotif);

        Notification freshUnreadNotif = new Notification();
        freshUnreadNotif.setUser(user);
        freshUnreadNotif.setTitle("Fresh unread");
        freshUnreadNotif.setRead(false);
        freshUnreadNotif = notificationRepository.saveAndFlush(freshUnreadNotif);

        ProcessedWebhookEvent oldWebhook = webhookEventRepository.saveAndFlush(
                new ProcessedWebhookEvent("evt_old_hk", "checkout.session.completed", LocalDateTime.now().minusDays(45)));
        ProcessedWebhookEvent freshWebhook = webhookEventRepository.saveAndFlush(
                new ProcessedWebhookEvent("evt_fresh_hk", "checkout.session.completed", LocalDateTime.now().minusDays(2)));

        WorkAuthenticityProof oldPracticeProof = new WorkAuthenticityProof();
        oldPracticeProof.setUser(user);
        oldPracticeProof.setArtifactType(ArtifactType.CODE_SNIPPET);
        oldPracticeProof.setBlindTitle("Old Practice");
        oldPracticeProof.setPractice(true);
        oldPracticeProof.setStatus(VivaProofStatus.COMPLETED);
        oldPracticeProof = proofRepository.saveAndFlush(oldPracticeProof);

        WorkAuthenticityProof verifiedProof = new WorkAuthenticityProof();
        verifiedProof.setUser(user);
        verifiedProof.setArtifactType(ArtifactType.CODE_SNIPPET);
        verifiedProof.setBlindTitle("Official Verified");
        verifiedProof.setPractice(false);
        verifiedProof.setStatus(VivaProofStatus.COMPLETED);
        verifiedProof = proofRepository.saveAndFlush(verifiedProof);

        AiStudioUsageLog oldAiLog = new AiStudioUsageLog();
        oldAiLog.setUser(user);
        oldAiLog.setActionType("AI_JOB_DRAFT");
        oldAiLog = aiUsageLogRepository.saveAndFlush(oldAiLog);

        // Backdate created_at via JDBC so @CreationTimestamp does not mask test cutoff
        Timestamp fortyDaysAgo = Timestamp.valueOf(LocalDateTime.now().minusDays(40));
        Timestamp seventyDaysAgo = Timestamp.valueOf(LocalDateTime.now().minusDays(70));
        jdbcTemplate.update("UPDATE orders SET created_at = ? WHERE id IN (?, ?)",
                fortyDaysAgo, staleExpiredOrder.getId(), completedOldOrder.getId());
        jdbcTemplate.update("UPDATE notifications SET created_at = ? WHERE id = ?",
                fortyDaysAgo, oldReadNotif.getId());
        jdbcTemplate.update("UPDATE work_authenticity_proofs SET created_at = ? WHERE id IN (?, ?)",
                fortyDaysAgo, oldPracticeProof.getId(), verifiedProof.getId());
        jdbcTemplate.update("UPDATE ai_studio_usage_logs SET created_at = ? WHERE id = ?",
                seventyDaysAgo, oldAiLog.getId());

        housekeepingService.runDailyHousekeeping();
        entityManager.clear();

        assertThat(orderRepository.findById(staleExpiredOrder.getId())).isEmpty();
        assertThat(orderRepository.findById(completedOldOrder.getId())).isPresent();
        assertThat(notificationRepository.findById(oldReadNotif.getId())).isEmpty();
        assertThat(notificationRepository.findById(freshUnreadNotif.getId())).isPresent();
        assertThat(webhookEventRepository.findById(oldWebhook.getEventId())).isEmpty();
        assertThat(webhookEventRepository.findById(freshWebhook.getEventId())).isPresent();
        assertThat(proofRepository.findById(oldPracticeProof.getId())).isEmpty();
        assertThat(proofRepository.findById(verifiedProof.getId())).isPresent();
        assertThat(aiUsageLogRepository.findById(oldAiLog.getId())).isEmpty();
    }
}
