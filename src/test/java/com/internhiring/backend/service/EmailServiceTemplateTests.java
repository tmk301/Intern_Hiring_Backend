package com.internhiring.backend.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailServiceTemplateTests {

    @Test
    void renderEmailTemplateUsesBrandBookPaletteAndVietnameseFooter() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        SiteConfigService siteConfigService = mock(SiteConfigService.class);
        EmailAsyncExecutor asyncExecutor = mock(EmailAsyncExecutor.class);
        when(siteConfigService.getManagedSiteConfig()).thenReturn(Map.of());

        EmailService emailService = new EmailService(mailSender, siteConfigService, asyncExecutor);

        String otpHtml = emailService.buildAuthOtpEmailHtml(
                "Xin chào Minh Khuê, nhập mã sau:",
                "12345678",
                "https://intern-hiring.com.vn/verify",
                "Xác thực ngay",
                "Không chia sẻ mã này."
        );
        String rendered = emailService.renderEmailTemplate("Xác thực tài khoản", otpHtml);

        assertThat(rendered).contains("#2463EB");
        assertThat(rendered).contains("#0F3EA3");
        assertThat(rendered).contains("#F3F5F7");
        assertThat(rendered).contains("#E1E7EF");
        assertThat(rendered).contains("#E7B008");
        assertThat(rendered).contains("#252D37");
        assertThat(rendered).contains("12345678");
        assertThat(rendered).contains("Xác thực ngay");
        assertThat(rendered).contains("Email được gửi tự động từ hệ thống InternHiring");
    }

    @Test
    void buildAuthOtpEmailHtmlEscapesHtmlAndRejectsUnsafeLinks() {
        EmailService emailService = new EmailService(
                mock(JavaMailSender.class),
                mock(SiteConfigService.class),
                mock(EmailAsyncExecutor.class)
        );

        String html = emailService.buildAuthOtpEmailHtml(
                "<script>alert(1)</script>",
                "87654321",
                "javascript:alert(1)",
                "Click",
                "Note <b>safe</b>"
        );

        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt;");
        assertThat(html).doesNotContain("javascript:alert(1)");
        assertThat(html).contains("87654321");
    }
}
