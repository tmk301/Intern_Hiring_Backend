package com.internhiring.backend.service;

import com.internhiring.backend.entity.User;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${email.notifications.enabled:false}")
    private boolean emailNotificationsEnabled;

    @Value("${email.notifications.from:no-reply@intern-hiring.local}")
    private String fromAddress;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    public void sendNotificationEmail(User user, String title, String message) {
        if (!emailNotificationsEnabled || !StringUtils.hasText(smtpHost)) {
            log.debug("Email notifications are disabled or SMTP is not configured");
            return;
        }

        if (user == null || !StringUtils.hasText(user.getEmail())) {
            return;
        }

        try {
            SimpleMailMessage mailMessage = new SimpleMailMessage();
            mailMessage.setFrom(fromAddress);
            mailMessage.setTo(user.getEmail());
            mailMessage.setSubject(title);
            mailMessage.setText(message);
            mailSender.send(mailMessage);
        } catch (MailException e) {
            log.warn("Failed to send notification email to {}: {}", user.getEmail(), e.getMessage());
        }
    }

    @Async
    public void sendEmail(String to, String subject, String htmlContent) {
        if (!emailNotificationsEnabled || !StringUtils.hasText(smtpHost)) {
            log.debug("Email notifications are disabled or SMTP is not configured");
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            helper.setFrom(fromAddress);

            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to send email to {}: {}", to, e.getMessage());
        }
    }
}
