package com.internhiring.backend.service;

import com.internhiring.backend.entity.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class EmailServiceTests {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final SiteConfigService siteConfigService = mock(SiteConfigService.class);
    private final EmailAsyncExecutor asyncExecutor = mock(EmailAsyncExecutor.class);

    @AfterEach
    void cleanupTransactionSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void dispatchesEmailOnlyAfterTransactionCommits() {
        EmailService service = enabledEmailService();

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        service.sendEmail("user@example.com", "Subject", "<p>Body</p>");

        // Not dispatched before commit
        verify(asyncExecutor, never()).run(any());

        // Trigger commit callbacks
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(asyncExecutor).run(any());
    }

    @Test
    void doesNotSendNotificationEmailWhenUserOptedOut() {
        EmailService service = enabledEmailService();
        User user = new User();
        user.setEmail("optout@example.com");
        user.setEmailNotificationsEnabled(false);

        service.sendNotificationEmail(user, "Title", "Message");

        verify(asyncExecutor, never()).run(any());
    }

    private EmailService enabledEmailService() {
        EmailService service = new EmailService(mailSender, siteConfigService, asyncExecutor);
        ReflectionTestUtils.setField(service, "emailNotificationsEnabled", true);
        return service;
    }
}
