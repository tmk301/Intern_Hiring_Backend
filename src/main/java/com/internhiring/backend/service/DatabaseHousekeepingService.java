package com.internhiring.backend.service;

import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.repository.AiStudioUsageLogRepository;
import com.internhiring.backend.repository.AuditLogRepository;
import com.internhiring.backend.repository.NotificationRepository;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.ProcessedWebhookEventRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import com.internhiring.backend.repository.WorkVivaTurnRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.housekeeping.enabled", havingValue = "true", matchIfMissing = true)
public class DatabaseHousekeepingService {

    private static final List<OrderStatus> STALE_ORDER_STATUSES = List.of(
            OrderStatus.EXPIRED,
            OrderStatus.CANCELLED,
            OrderStatus.FAILED
    );

    private final OrderRepository orderRepository;
    private final NotificationRepository notificationRepository;
    private final ProcessedWebhookEventRepository processedWebhookEventRepository;
    private final WorkVivaTurnRepository workVivaTurnRepository;
    private final WorkAuthenticityProofRepository workAuthenticityProofRepository;
    private final AiStudioUsageLogRepository aiStudioUsageLogRepository;
    private final AuditLogRepository auditLogRepository;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.housekeeping.stale-order-days:30}")
    private int staleOrderDays;

    @Value("${app.housekeeping.read-notification-days:30}")
    private int readNotificationDays;

    @Value("${app.housekeeping.unread-notification-days:90}")
    private int unreadNotificationDays;

    @Value("${app.housekeeping.webhook-event-days:30}")
    private int webhookEventDays;

    @Value("${app.housekeeping.practice-proof-days:7}")
    private int practiceProofDays;

    @Value("${app.housekeeping.abandoned-viva-hours:24}")
    private int abandonedVivaHours;

    @Value("${app.housekeeping.ai-usage-log-days:60}")
    private int aiUsageLogDays;

    @Value("${app.housekeeping.audit-log-days:180}")
    private int auditLogDays;

    @Scheduled(cron = "${app.housekeeping.cron:0 30 3 * * *}")
    public void runDailyHousekeeping() {
        LocalDateTime now = LocalDateTime.now();

        int deletedOrders = staleOrderDays > 0
                ? runInTx(() -> orderRepository.deleteStaleUnreferencedOrders(STALE_ORDER_STATUSES, now.minusDays(staleOrderDays)))
                : 0;

        int deletedReadNotifs = readNotificationDays > 0
                ? runInTx(() -> notificationRepository.deleteReadOlderThan(now.minusDays(readNotificationDays)))
                : 0;

        int deletedUnreadNotifs = unreadNotificationDays > 0
                ? runInTx(() -> notificationRepository.deleteUnreadOlderThan(now.minusDays(unreadNotificationDays)))
                : 0;

        int deletedWebhooks = webhookEventDays > 0
                ? runInTx(() -> processedWebhookEventRepository.deleteOlderThan(now.minusDays(webhookEventDays)))
                : 0;

        int deletedPracticeProofs = practiceProofDays > 0
                ? runInTx(() -> {
                    LocalDateTime cutoff = now.minusDays(practiceProofDays);
                    workVivaTurnRepository.deleteTurnsForExpiredPracticeProofs(cutoff);
                    return workAuthenticityProofRepository.deleteExpiredPracticeProofs(cutoff);
                })
                : 0;

        int deletedAbandonedViva = abandonedVivaHours > 0
                ? runInTx(() -> {
                    LocalDateTime cutoff = now.minusHours(abandonedVivaHours);
                    workVivaTurnRepository.deleteTurnsForAbandonedInVivaProofs(cutoff);
                    return workAuthenticityProofRepository.deleteAbandonedInVivaProofs(cutoff);
                })
                : 0;

        int deletedAiLogs = aiUsageLogDays > 0
                ? runInTx(() -> aiStudioUsageLogRepository.deleteOlderThan(now.minusDays(aiUsageLogDays)))
                : 0;

        int deletedAuditLogs = auditLogDays > 0
                ? runInTx(() -> auditLogRepository.deleteOlderThan(now.minusDays(auditLogDays)))
                : 0;

        int total = deletedOrders + deletedReadNotifs + deletedUnreadNotifs + deletedWebhooks
                + deletedPracticeProofs + deletedAbandonedViva + deletedAiLogs + deletedAuditLogs;
        if (total > 0) {
            log.info(
                    "Database housekeeping removed {} rows (orders={}, readNotifs={}, unreadNotifs={}, webhooks={}, practiceProofs={}, abandonedViva={}, aiLogs={}, auditLogs={})",
                    total, deletedOrders, deletedReadNotifs, deletedUnreadNotifs, deletedWebhooks,
                    deletedPracticeProofs, deletedAbandonedViva, deletedAiLogs, deletedAuditLogs);
        }
    }

    private int runInTx(Supplier<Integer> action) {
        Integer result = transactionTemplate.execute(status -> action.get());
        return result != null ? result : 0;
    }
}
