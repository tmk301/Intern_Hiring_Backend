package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.entity.User;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;
    private final SiteConfigService siteConfigService;
    private final EmailAsyncExecutor asyncExecutor;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();

    @Value("${email.notifications.enabled:false}")
    private boolean emailNotificationsEnabled;

    @Value("${email.notifications.edge-url:}")
    private String edgeEmailUrl;

    @Value("${email.notifications.edge-secret:}")
    private String edgeEmailSecret;

    @Value("${email.notifications.from:no-reply@intern-hiring.local}")
    private String fromAddress;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    @Value("${email.resend.api-key:}")
    private String resendApiKey;

    @Value("${email.resend.from:${email.notifications.from:InternHiring <onboarding@resend.dev>}}")
    private String resendFromAddress;

    public void sendNotificationEmail(User user, String title, String message) {
        if (!emailNotificationsEnabled) {
            log.debug("Email notifications are disabled");
            return;
        }

        if (user == null || !user.isEmailNotificationsEnabled() || !StringUtils.hasText(user.getEmail())) {
            return;
        }

        if (!StringUtils.hasText(title) || !StringUtils.hasText(message)) {
            log.debug("Skip notification email because title or message is empty");
            return;
        }

        String recipientEmail = user.getEmail();
        dispatchAfterCommit(() -> deliverNotificationEmail(recipientEmail, title, message));
    }

    public void sendEmail(String to, String subject, String htmlContent) {
        if (!emailNotificationsEnabled) {
            log.debug("Email notifications are disabled");
            return;
        }

        if (!StringUtils.hasText(to) || !StringUtils.hasText(subject)) {
            return;
        }

        dispatchAfterCommit(() -> deliverEmail(to, subject, htmlContent));
    }

    public boolean isResendConfigured() {
        return StringUtils.hasText(resendApiKey);
    }

    public void sendAuthEmail(String to, String subject, String title, String contentHtml) {
        if (!StringUtils.hasText(to) || !StringUtils.hasText(subject)) {
            throw new IllegalArgumentException("Recipient email and subject are required");
        }
        if (!StringUtils.hasText(resendApiKey)) {
            throw new IllegalStateException("RESEND_API_KEY is not configured on backend");
        }
        sendResendEmailOrThrow(to, subject, title, contentHtml);
    }

    public String buildAuthOtpEmailHtml(
            String intro,
            String otpCode,
            String actionUrl,
            String actionLabel,
            String securityNote
    ) {
        StringBuilder html = new StringBuilder();
        if (StringUtils.hasText(intro)) {
            html.append("<p style=\"margin:0 0 18px;color:#252D37;font-size:15px;line-height:1.65;\">")
                    .append(escapeHtml(intro))
                    .append("</p>");
        }
        if (StringUtils.hasText(otpCode)) {
            html.append("<div style=\"margin:20px 0;padding:18px 20px;background-color:#F3F5F7;border:1px solid #E1E7EF;border-radius:10px;text-align:center;\">")
                    .append("<div style=\"font-size:11px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;color:#65758B;margin-bottom:8px;\">")
                    .append("Mã xác thực OTP")
                    .append("</div>")
                    .append("<div style=\"font-family:'Courier New',Courier,monospace;font-size:30px;font-weight:800;letter-spacing:6px;color:#0F3EA3;line-height:1.2;\">")
                    .append(escapeHtml(otpCode))
                    .append("</div>")
                    .append("</div>");
        }
        if (StringUtils.hasText(actionUrl) && StringUtils.hasText(actionLabel)
                && (actionUrl.startsWith("https://") || actionUrl.startsWith("http://"))) {
            html.append("<div style=\"margin:22px 0;text-align:center;\">")
                    .append("<a href=\"").append(escapeHtml(actionUrl)).append("\" ")
                    .append("style=\"display:inline-block;padding:12px 26px;background-color:#2463EB;color:#FFFFFF;font-size:14px;font-weight:700;text-decoration:none;border-radius:8px;\">")
                    .append(escapeHtml(actionLabel))
                    .append("</a>")
                    .append("</div>");
        }
        if (StringUtils.hasText(securityNote)) {
            html.append("<div style=\"margin:18px 0 0;padding:12px 14px;background-color:#FEF9E7;border-left:4px solid #E7B008;border-radius:6px;font-size:13px;line-height:1.55;color:#252D37;\">")
                    .append(escapeHtml(securityNote))
                    .append("</div>");
        }
        return html.toString();
    }

    private void dispatchAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    asyncExecutor.run(task);
                }
            });
            return;
        }
        asyncExecutor.run(task);
    }

    private void deliverNotificationEmail(String recipientEmail, String title, String message) {
        if (StringUtils.hasText(resendApiKey)) {
            String contentHtml = "<p style=\"margin:0;\">" + escapeHtml(message).replace("\n", "<br />") + "</p>";
            sendResendEmail(recipientEmail, "[InternHiring] " + title, title, contentHtml);
            return;
        }

        if (!StringUtils.hasText(edgeEmailUrl) || !StringUtils.hasText(edgeEmailSecret)) {
            log.warn("Email notifications are enabled but neither RESEND_API_KEY nor Supabase Edge Function is configured");
            return;
        }

        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "to", recipientEmail,
                    "subject", "[InternHiring] " + title,
                    "title", title,
                    "message", message,
                    "template", getEmailTemplate()
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(edgeEmailUrl))
                    .header("Content-Type", "application/json")
                    .header("x-edge-secret", edgeEmailSecret)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Failed to send notification email to {}. Edge Function returned {}: {}",
                        recipientEmail, response.statusCode(), response.body());
            }
        } catch (Exception e) {
            log.warn("Failed to call notification email Edge Function for {}: {}", recipientEmail, e.getMessage());
        }
    }

    private void deliverEmail(String to, String subject, String htmlContent) {
        if (StringUtils.hasText(resendApiKey)) {
            sendResendEmail(to, subject, subject.replace("[InternHiring]", "").trim(), htmlContent);
            return;
        }

        if (!StringUtils.hasText(smtpHost)) {
            log.debug("SMTP is not configured");
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(renderEmailTemplate(subject.replace("[InternHiring]", "").trim(), htmlContent), true);
            helper.setFrom(fromAddress);

            mailSender.send(message);
        } catch (Exception e) {
            log.warn("Failed to send email to {}: {}", to, e.getMessage());
        }
    }

    private void sendResendEmail(String to, String subject, String title, String contentHtml) {
        try {
            sendResendEmailOrThrow(to, subject, title, contentHtml);
        } catch (Exception e) {
            log.warn("Failed to send Resend email to {}: {}", to, e.getMessage());
        }
    }

    private void sendResendEmailOrThrow(String to, String subject, String title, String contentHtml) {
        if (!StringUtils.hasText(to) || !StringUtils.hasText(subject)) {
            return;
        }

        if (!StringUtils.hasText(resendApiKey)) {
            log.warn("Resend API key is not configured");
            throw new IllegalStateException("Resend API key is not configured");
        }

        try {
            String html = renderEmailTemplate(StringUtils.hasText(title) ? title : subject, contentHtml);
            String body = objectMapper.writeValueAsString(Map.of(
                    "from", resendFromAddress,
                    "to", to,
                    "subject", subject,
                    "html", html
            ));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.resend.com/emails"))
                    .header("Authorization", "Bearer " + resendApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Failed to send Resend email to {}. Resend returned {}: {}",
                        to, response.statusCode(), response.body());
                throw new IllegalStateException("Resend API returned status " + response.statusCode() + ": " + response.body());
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to call Resend API: " + e.getMessage(), e);
        }
    }

    public String renderEmailTemplate(String title, String contentHtml) {
        Map<String, Object> template = getEmailTemplate();
        String brandName = stringValue(template, "brandName", "InternHiring");
        String headerImageUrl = safeImageUrl(stringValue(template, "headerImageUrl", ""));
        String backgroundColor = safeColor(stringValue(template, "backgroundColor", "#F3F5F7"), "#F3F5F7");
        String cardColor = safeColor(stringValue(template, "cardColor", "#FFFFFF"), "#FFFFFF");
        String textColor = safeColor(stringValue(template, "textColor", "#252D37"), "#252D37");
        String accentColor = safeColor(stringValue(template, "accentColor", "#2463EB"), "#2463EB");
        int fontSize = intValue(template, "fontSize", 15, 12, 25);
        String footerText = stringValue(template, "footerText",
                "Email được gửi tự động từ hệ thống InternHiring — Kết nối Sinh viên & Doanh nghiệp.");

        String imageHtml = StringUtils.hasText(headerImageUrl)
                ? "<img src=\"" + escapeHtml(headerImageUrl) + "\" alt=\"" + escapeHtml(brandName)
                        + "\" style=\"display:block;width:100%;max-width:100%;height:auto;max-height:240px;object-fit:contain;border-radius:10px;margin-bottom:20px;\" />"
                : "";

        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\" /><meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\" /></head>"
                + "<body style=\"margin:0;padding:0;background-color:" + backgroundColor + ";font-family:'Segoe UI',Arial,Helvetica,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background-color:" + backgroundColor + ";padding:28px 14px;\">"
                + "<tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:600px;background-color:" + cardColor + ";border:1px solid #E1E7EF;border-radius:12px;overflow:hidden;\">"
                + "<tr><td style=\"height:5px;background-color:" + accentColor + ";font-size:0;line-height:0;\">&nbsp;</td></tr>"
                + "<tr><td style=\"padding:28px 28px 24px;\">"
                + imageHtml
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin-bottom:18px;\"><tr>"
                + "<td style=\"font-size:20px;font-weight:800;letter-spacing:-0.3px;color:" + accentColor + ";\">"
                + escapeHtml(brandName)
                + "</td>"
                + "<td align=\"right\">"
                + "<span style=\"display:inline-block;padding:4px 10px;border-radius:999px;background-color:#EFF6FF;border:1px solid #DBEAFE;font-size:11px;font-weight:700;color:#0F3EA3;\">"
                + "Thông báo chính thức"
                + "</span>"
                + "</td>"
                + "</tr></table>"
                + "<h1 style=\"font-size:22px;font-weight:700;line-height:1.35;color:#0F3EA3;margin:0 0 14px;\">"
                + escapeHtml(title)
                + "</h1>"
                + "<div style=\"font-size:" + fontSize + "px;line-height:1.7;color:" + textColor + ";\">"
                + contentHtml
                + "</div>"
                + "<div style=\"height:1px;background-color:#E1E7EF;margin:24px 0 18px;\"></div>"
                + "<p style=\"font-size:12px;line-height:1.6;color:#65758B;margin:0;text-align:center;\">"
                + escapeHtml(footerText)
                + "</p>"
                + "</td></tr>"
                + "</table>"
                + "</td></tr>"
                + "</table>"
                + "</body></html>";
    }

    private Map<String, Object> getEmailTemplate() {
        Object rawTemplate = siteConfigService.getManagedSiteConfig().get("emailTemplate");
        if (rawTemplate instanceof Map<?, ?> source) {
            Map<String, Object> template = new LinkedHashMap<>();
            source.forEach((key, value) -> {
                if (key instanceof String stringKey) {
                    template.put(stringKey, value);
                }
            });
            return template;
        }
        return Map.of();
    }

    private String stringValue(Map<String, Object> source, String key, String fallback) {
        Object value = source.get(key);
        return value instanceof String stringValue && StringUtils.hasText(stringValue) ? stringValue.trim() : fallback;
    }

    private int intValue(Map<String, Object> source, String key, int fallback, int min, int max) {
        Object value = source.get(key);
        int number = fallback;
        if (value instanceof Number numericValue) {
            number = numericValue.intValue();
        }
        return Math.max(min, Math.min(max, number));
    }

    private String safeColor(String value, String fallback) {
        return value.matches("^#[0-9a-fA-F]{6}$") ? value : fallback;
    }

    private String safeImageUrl(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return value.startsWith("https://") || value.startsWith("http://") || value.startsWith("/") ? value : "";
    }

    private String escapeHtml(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#039;");
    }
}
