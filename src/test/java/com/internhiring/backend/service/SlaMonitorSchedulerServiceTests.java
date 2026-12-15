package com.internhiring.backend.service;

import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.util.Translator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SlaMonitorSchedulerServiceTests {

    private static final List<JobApplicationStatus> ACTIVE_SLA_STATUSES = List.of(
            JobApplicationStatus.PENDING,
            JobApplicationStatus.BLIND_REVIEW
    );

    private JobApplicationRepository applicationRepository;
    private CompanyRepository companyRepository;
    private SiteConfigService siteConfigService;
    private NotificationService notificationService;
    private SlaMetricsService slaMetricsService;
    private SlaMonitorSchedulerService scheduler;

    @BeforeAll
    static void initTranslator() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setUseCodeAsDefaultMessage(true);
        new Translator(messageSource);
    }

    @BeforeEach
    void setUp() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        applicationRepository = mock(JobApplicationRepository.class);
        companyRepository = mock(CompanyRepository.class);
        siteConfigService = mock(SiteConfigService.class);
        notificationService = mock(NotificationService.class);

        when(siteConfigService.getSlaBlockThreshold()).thenReturn(3);
        slaMetricsService = new SlaMetricsService(companyRepository, applicationRepository, siteConfigService);
        scheduler = new SlaMonitorSchedulerService(
                applicationRepository, slaMetricsService, notificationService, 24L, 7L);
    }

    @AfterEach
    void tearDown() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void sendSlaRemindersMarksFlagSendsNotificationAndLeaksZeroCandidatePii() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 10, 10, 0);
        User recruiter = recruiter(10L, "hr@acme.com");
        User candidate = sensitiveCandidate(99L);
        Job job = job(100L, "Java Backend Intern", recruiter);

        JobApplication blindApp = application(1001L, job, candidate, JobApplicationStatus.BLIND_REVIEW, true);
        blindApp.setAnonymousCode("CAND-88AA");
        blindApp.setSlaDeadlineAt(now.plusHours(12));
        blindApp.setSlaReminderSent(false);

        when(applicationRepository.findApplicationsNeedingSlaReminder(
                ACTIVE_SLA_STATUSES, now, now.plusHours(24)))
                .thenReturn(List.of(blindApp));

        scheduler.sendSlaReminders(now);

        assertThat(blindApp.isSlaReminderSent()).isTrue();
        verify(applicationRepository).save(blindApp);

        ArgumentCaptor<String> titleCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService).sendNotification(
                eq(recruiter),
                eq(blindApp),
                titleCaptor.capture(),
                descCaptor.capture(),
                eq("SLA_REMINDER_24H"),
                eq(true)
        );

        String combined = titleCaptor.getValue() + " | " + descCaptor.getValue();
        assertThat(combined)
                .contains("Java Backend Intern")
                .contains("2026-06-10 22:00");
        assertZeroCandidatePii(combined, candidate, blindApp.getAppliedCvUrl());
    }

    @Test
    void markOverdueApplicationsTransitionsAndBlocksPostingAtThreshold3WithoutLeakingPii() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 15, 14, 30);
        User recruiter = recruiter(20L, "recruiter@beta.com");
        Company company = companyFor(recruiter);
        Job job = job(200L, "Frontend Intern", recruiter);

        User candidate1 = sensitiveCandidate(201L);
        User candidate2 = sensitiveCandidate(202L);
        User candidate3 = sensitiveCandidate(203L);
        User candidate4 = sensitiveCandidate(204L);

        JobApplication app1 = application(2001L, job, candidate1, JobApplicationStatus.PENDING, false);
        app1.setSlaDeadlineAt(now.minusHours(3));
        JobApplication app2 = application(2002L, job, candidate2, JobApplicationStatus.BLIND_REVIEW, true);
        app2.setSlaDeadlineAt(now.minusHours(2));
        JobApplication app3 = application(2003L, job, candidate3, JobApplicationStatus.BLIND_REVIEW, true);
        app3.setSlaDeadlineAt(now.minusHours(1));
        JobApplication app4 = application(2004L, job, candidate4, JobApplicationStatus.PENDING, false);
        app4.setSlaDeadlineAt(now.minusMinutes(10));

        when(companyRepository.findByRecruiterIdForUpdate(20L)).thenReturn(Optional.of(company));

        // Applications 1 and 2 go overdue -> below threshold (3), NOT blocked yet
        when(applicationRepository.findApplicationsPastSlaDeadline(ACTIVE_SLA_STATUSES, now))
                .thenReturn(List.of(app1, app2));

        scheduler.markOverdueApplications(now);

        assertThat(app1.getStatus()).isEqualTo(JobApplicationStatus.OVERDUE);
        assertThat(app1.getSlaOverdueAt()).isEqualTo(now);
        assertThat(app1.getSlaMet()).isFalse();

        assertThat(app2.getStatus()).isEqualTo(JobApplicationStatus.OVERDUE);
        assertThat(app2.getSlaOverdueAt()).isEqualTo(now);
        assertThat(app2.getSlaMet()).isFalse();

        assertThat(company.getSlaTotalEvaluated()).isEqualTo(2);
        assertThat(company.getSlaOnTimeCount()).isEqualTo(0);
        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(2);
        assertThat(company.isPostingBlockedBySla()).isFalse();

        verify(notificationService, times(2)).sendNotification(
                eq(recruiter), any(JobApplication.class), anyString(), anyString(), eq("SLA_OVERDUE"), eq(true));
        verify(notificationService, never()).sendNotification(
                any(), any(), anyString(), anyString(), eq("SLA_POSTING_BLOCKED"), eq(true));

        // Application 3 goes overdue -> hits threshold (3), posting becomes blocked + SLA_POSTING_BLOCKED sent
        when(applicationRepository.findApplicationsPastSlaDeadline(ACTIVE_SLA_STATUSES, now))
                .thenReturn(List.of(app3));
        when(applicationRepository.countByJobRecruiterIdAndStatus(20L, JobApplicationStatus.OVERDUE))
                .thenReturn(3L);

        scheduler.markOverdueApplications(now);

        assertThat(app3.getStatus()).isEqualTo(JobApplicationStatus.OVERDUE);
        assertThat(app3.getSlaMet()).isFalse();
        assertThat(company.getSlaTotalEvaluated()).isEqualTo(3);
        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(3);
        assertThat(company.isPostingBlockedBySla()).isTrue();

        ArgumentCaptor<String> overdueTitleCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> overdueDescCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(3)).sendNotification(
                eq(recruiter), any(JobApplication.class), overdueTitleCaptor.capture(), overdueDescCaptor.capture(),
                eq("SLA_OVERDUE"), eq(true));

        ArgumentCaptor<String> blockedTitleCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> blockedDescCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService, times(1)).sendNotification(
                eq(recruiter), eq(app3), blockedTitleCaptor.capture(), blockedDescCaptor.capture(),
                eq("SLA_POSTING_BLOCKED"), eq(true));

        for (int i = 0; i < overdueTitleCaptor.getAllValues().size(); i++) {
            String text = overdueTitleCaptor.getAllValues().get(i) + " | " + overdueDescCaptor.getAllValues().get(i);
            assertZeroCandidatePii(text, candidate1, app1.getAppliedCvUrl());
            assertZeroCandidatePii(text, candidate2, app2.getAppliedCvUrl());
            assertZeroCandidatePii(text, candidate3, app3.getAppliedCvUrl());
        }
        String blockedText = blockedTitleCaptor.getValue() + " | " + blockedDescCaptor.getValue();
        assertThat(blockedText).contains("3");
        assertZeroCandidatePii(blockedText, candidate3, app3.getAppliedCvUrl());

        // Application 4 goes overdue while already blocked -> must NOT resend SLA_POSTING_BLOCKED
        when(applicationRepository.findApplicationsPastSlaDeadline(ACTIVE_SLA_STATUSES, now))
                .thenReturn(List.of(app4));

        scheduler.markOverdueApplications(now);

        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(4);
        assertThat(company.isPostingBlockedBySla()).isTrue();
        verify(notificationService, times(1)).sendNotification(
                any(), any(), anyString(), anyString(), eq("SLA_POSTING_BLOCKED"), eq(true));
    }

    @Test
    void resolvingOverdueApplicationAutoUnblocksPostingAndPreservesReputationPenalty() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 20, 12, 0);
        User recruiter = recruiter(30L, "blocked@gamma.com");
        Company company = companyFor(recruiter);
        company.setSlaTotalEvaluated(5);
        company.setSlaOnTimeCount(2);
        company.setSlaOverdueActiveCount(3);
        company.setSlaRespondedCount(2);
        company.setAvgResponseHours(10.0);
        company.setPostingBlockedBySla(true);

        Job job = job(300L, "Data Intern", recruiter);
        User candidate = sensitiveCandidate(301L);
        JobApplication overdueApp = application(3001L, job, candidate, JobApplicationStatus.OVERDUE, false);
        overdueApp.setAppliedAt(now.minusDays(9)); // 216 hours
        overdueApp.setSlaDeadlineAt(now.minusDays(2));
        overdueApp.setSlaOverdueAt(now.minusDays(2));
        overdueApp.setSlaMet(false);
        overdueApp.setFirstRespondedAt(null);

        when(companyRepository.findByRecruiterIdForUpdate(30L)).thenReturn(Optional.of(company));

        slaMetricsService.recordFirstResponse(30L, overdueApp, JobApplicationStatus.OVERDUE, now);

        assertThat(overdueApp.getFirstRespondedAt()).isEqualTo(now);
        assertThat(overdueApp.getSlaMet()).isFalse();
        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(2);
        assertThat(company.isPostingBlockedBySla()).isFalse();
        assertThat(company.getSlaTotalEvaluated()).isEqualTo(5);
        assertThat(company.getSlaOnTimeCount()).isEqualTo(2);
        assertThat(company.getSlaRespondedCount()).isEqualTo(3);
        assertThat(company.getAvgResponseHours()).isCloseTo((10.0 * 2 + 216.0) / 3.0, within(0.01));
        verify(companyRepository).save(company);
    }

    @Test
    void resolvingOverdueApplicationStaysBlockedUntilBelowThreshold() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 20, 12, 0);
        User recruiter = recruiter(31L, "blocked2@gamma.com");
        Company company = companyFor(recruiter);
        company.setSlaTotalEvaluated(4);
        company.setSlaOverdueActiveCount(4);
        company.setPostingBlockedBySla(true);

        Job job = job(301L, "QA Intern", recruiter);
        JobApplication overdue1 = application(3101L, job, sensitiveCandidate(311L), JobApplicationStatus.OVERDUE, false);
        overdue1.setAppliedAt(now.minusHours(100));
        overdue1.setSlaMet(false);

        JobApplication overdue2 = application(3102L, job, sensitiveCandidate(312L), JobApplicationStatus.OVERDUE, false);
        overdue2.setAppliedAt(now.minusHours(100));
        overdue2.setSlaMet(false);

        when(companyRepository.findByRecruiterIdForUpdate(31L)).thenReturn(Optional.of(company));

        slaMetricsService.recordFirstResponse(31L, overdue1, JobApplicationStatus.OVERDUE, now);
        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(3);
        assertThat(company.isPostingBlockedBySla()).isTrue();

        slaMetricsService.recordFirstResponse(31L, overdue2, JobApplicationStatus.OVERDUE, now);
        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(2);
        assertThat(company.isPostingBlockedBySla()).isFalse();
    }

    @Test
    void expireOverdueApplicationsClosesPastGraceDecrementsCountUnblocksAndNotifiesCandidate() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 25, 9, 0);
        LocalDateTime expectedGraceCutoff = now.minusDays(7);

        User recruiter = recruiter(40L, "recruiter@delta.com");
        Company company = companyFor(recruiter);
        company.setSlaTotalEvaluated(4);
        company.setSlaOnTimeCount(1);
        company.setSlaOverdueActiveCount(3);
        company.setPostingBlockedBySla(true);

        Job job = job(400L, "Mobile Intern", recruiter);
        User candidate = sensitiveCandidate(401L);
        JobApplication expiredCandidateApp = application(4001L, job, candidate, JobApplicationStatus.OVERDUE, false);
        expiredCandidateApp.setSlaOverdueAt(now.minusDays(8));
        expiredCandidateApp.setSlaMet(false);

        when(companyRepository.findByRecruiterIdForUpdate(40L)).thenReturn(Optional.of(company));
        when(applicationRepository.findOverdueApplicationsPastGrace(
                JobApplicationStatus.OVERDUE, expectedGraceCutoff))
                .thenReturn(List.of(expiredCandidateApp));

        scheduler.expireOverdueApplications(now);

        assertThat(expiredCandidateApp.getStatus()).isEqualTo(JobApplicationStatus.EXPIRED_NO_RESPONSE);
        assertThat(expiredCandidateApp.getSlaMet()).isFalse();
        verify(applicationRepository).save(expiredCandidateApp);

        assertThat(company.getSlaOverdueActiveCount()).isEqualTo(2);
        assertThat(company.isPostingBlockedBySla()).isFalse();
        assertThat(company.getSlaTotalEvaluated()).isEqualTo(4);
        assertThat(company.getSlaOnTimeCount()).isEqualTo(1);
        verify(companyRepository).save(company);

        ArgumentCaptor<String> descCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationService).sendNotification(
                eq(candidate),
                eq(expiredCandidateApp),
                anyString(),
                descCaptor.capture(),
                eq("APPLICATION_EXPIRED_NO_RESPONSE"),
                eq(true)
        );
        assertThat(descCaptor.getValue()).contains("Mobile Intern");
    }

    @Test
    void runSlaMonitorInvokesAllThreePhasesWithExpectedTimeWindows() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 30, 8, 0);
        when(applicationRepository.findApplicationsNeedingSlaReminder(anyList(), any(), any())).thenReturn(List.of());
        when(applicationRepository.findApplicationsPastSlaDeadline(anyList(), any())).thenReturn(List.of());
        when(applicationRepository.findOverdueApplicationsPastGrace(any(), any())).thenReturn(List.of());

        scheduler.runSlaMonitor(now);

        verify(applicationRepository).findApplicationsNeedingSlaReminder(
                ACTIVE_SLA_STATUSES, now, now.plusHours(24));
        verify(applicationRepository).findApplicationsPastSlaDeadline(ACTIVE_SLA_STATUSES, now);
        verify(applicationRepository).findOverdueApplicationsPastGrace(
                JobApplicationStatus.OVERDUE, now.minusDays(7));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void assertZeroCandidatePii(String content, User candidate, String cvUrl) {
        assertThat(content)
                .doesNotContain(candidate.getFirstName())
                .doesNotContain(candidate.getLastName())
                .doesNotContain(candidate.getEmail())
                .doesNotContain(candidate.getPhoneNumber())
                .doesNotContain(cvUrl);
    }

    private static User recruiter(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFirstName("HR");
        u.setLastName("Lead");
        u.setRole(Role.RECRUITER);
        u.setEmailNotificationsEnabled(true);
        return u;
    }

    private static User sensitiveCandidate(Long id) {
        User u = new User();
        u.setId(id);
        u.setFirstName("MinhSensitive" + id);
        u.setLastName("TranPrivate" + id);
        u.setEmail("secret.cand." + id + "@university.edu");
        u.setPhoneNumber("0987654" + id);
        u.setRole(Role.CANDIDATE);
        u.setEmailNotificationsEnabled(true);
        return u;
    }

    private static Company companyFor(User recruiter) {
        Company c = new Company();
        c.setId(recruiter.getId() * 100);
        c.setRecruiter(recruiter);
        c.setCompanyDisplayName("TechCo");
        c.setCompanyFullName("TechCo LLC");
        return c;
    }

    private static Job job(Long id, String title, User recruiter) {
        Job j = new Job();
        j.setId(id);
        j.setTitle(title);
        j.setCompany("TechCo");
        j.setRecruiter(recruiter);
        j.setStatus(JobStatus.APPROVED);
        j.setSlaDays(7);
        return j;
    }

    private static JobApplication application(
            Long id,
            Job job,
            User applicant,
            JobApplicationStatus status,
            boolean blind) {
        JobApplication app = new JobApplication();
        app.setId(id);
        app.setJob(job);
        app.setApplicant(applicant);
        app.setAppliedCvUrl("https://cdn.example.com/private-cv-" + id + ".pdf");
        app.setStatus(status);
        app.setBlind(blind);
        app.setAppliedAt(LocalDateTime.of(2026, 6, 1, 9, 0));
        return app;
    }
}
