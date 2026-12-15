package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.dto.SlaMetricsResponse;
import com.internhiring.backend.entity.CategoryKey;
import com.internhiring.backend.entity.CategoryOption;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SiteConfig;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.GlobalExceptionHandler;
import com.internhiring.backend.exception.SlaPostingBlockedException;
import com.internhiring.backend.repository.CategoryOptionRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.SiteConfigRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SlaPhase1ServiceTests {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @BeforeAll
    static void initTranslator() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setUseCodeAsDefaultMessage(true);
        new Translator(messageSource);
    }

    @BeforeEach
    void setEnglishLocale() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
    }

    @AfterEach
    void clearLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    // -------------------------------------------------------------------------
    // 1. Apply SLA Deadline Assignment & Candidate getMyApplications Mapping
    // -------------------------------------------------------------------------

    @Test
    void applyForJobAssignsDefault7DaySlaDeadlineAndNonBlindFlags() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        JobApplicationService service = new JobApplicationService(
                appRepo, userRepo, jobRepo, jobService, notificationService, emailService);

        User candidate = candidateWithCv(10L, "cv-1", "https://cdn.example.com/cv-1.pdf");
        User recruiter = recruiter(20L, "recruiter@acme.com");
        Job job = approvedJob(100L, recruiter, 7);

        when(appRepo.existsByJobIdAndApplicantId(100L, 10L)).thenReturn(false);
        when(userRepo.findById(10L)).thenReturn(Optional.of(candidate));
        when(userRepo.findById(20L)).thenReturn(Optional.of(recruiter));
        when(jobRepo.findById(100L)).thenReturn(Optional.of(job));

        ApplyJobRequest request = new ApplyJobRequest();
        request.setCvId("cv-1");

        LocalDateTime before = LocalDateTime.now();
        service.applyForJob(100L, 10L, request);
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<JobApplication> appCaptor = ArgumentCaptor.forClass(JobApplication.class);
        verify(appRepo).saveAndFlush(appCaptor.capture());

        JobApplication saved = appCaptor.getValue();
        assertThat(saved.getStatus()).isEqualTo(JobApplicationStatus.PENDING);
        assertThat(saved.isBlind()).isFalse();
        assertThat(saved.isSlaReminderSent()).isFalse();
        assertThat(saved.getSlaDeadlineAt())
                .isNotNull()
                .isAfterOrEqualTo(before.plusDays(7).minusSeconds(2))
                .isBeforeOrEqualTo(after.plusDays(7).plusSeconds(2));
    }

    @Test
    void applyForJobAssignsBoundaryCustomSlaDeadlines3And14DaysAndFallsBackWhenOutOfRange() {
        assertApplyDeadlineDays(3, 3);
        assertApplyDeadlineDays(14, 14);
        assertApplyDeadlineDays(2, 7);
        assertApplyDeadlineDays(15, 7);
    }

    private void assertApplyDeadlineDays(int configuredJobSlaDays, int expectedAppliedDays) {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        JobApplicationService service = new JobApplicationService(
                appRepo, userRepo, jobRepo, jobService, notificationService, emailService);

        User candidate = candidateWithCv(11L, "cv-1", "https://cdn.example.com/cv-1.pdf");
        User recruiter = recruiter(21L, "recruiter@acme.com");
        Job job = approvedJob(101L, recruiter, configuredJobSlaDays);

        when(appRepo.existsByJobIdAndApplicantId(101L, 11L)).thenReturn(false);
        when(userRepo.findById(11L)).thenReturn(Optional.of(candidate));
        when(userRepo.findById(21L)).thenReturn(Optional.of(recruiter));
        when(jobRepo.findById(101L)).thenReturn(Optional.of(job));

        ApplyJobRequest request = new ApplyJobRequest();
        request.setCvId("cv-1");

        LocalDateTime before = LocalDateTime.now();
        service.applyForJob(101L, 11L, request);
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<JobApplication> appCaptor = ArgumentCaptor.forClass(JobApplication.class);
        verify(appRepo).saveAndFlush(appCaptor.capture());

        JobApplication saved = appCaptor.getValue();
        assertThat(saved.isBlind()).isFalse();
        assertThat(saved.isSlaReminderSent()).isFalse();
        assertThat(saved.getSlaDeadlineAt())
                .isAfterOrEqualTo(before.plusDays(expectedAppliedDays).minusSeconds(2))
                .isBeforeOrEqualTo(after.plusDays(expectedAppliedDays).plusSeconds(2));
    }

    @Test
    void getMyApplicationsMapsAllSlaFieldsAndRejectionFeedback() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        JobApplicationService service = new JobApplicationService(
                appRepo, mock(UserRepository.class), mock(JobRepository.class),
                mock(JobService.class), mock(NotificationService.class), mock(EmailService.class));

        User candidate = candidateWithCv(10L, "cv-1", "https://cdn.example.com/cv-1.pdf");
        User recruiter = recruiter(20L, "rec@acme.com");
        Job job = approvedJob(100L, recruiter, 5);

        LocalDateTime appliedAt = LocalDateTime.of(2026, 5, 1, 9, 0);
        LocalDateTime deadline = LocalDateTime.of(2026, 5, 6, 9, 0);
        LocalDateTime overdueAt = LocalDateTime.of(2026, 5, 6, 9, 15);
        LocalDateTime respondedAt = LocalDateTime.of(2026, 5, 7, 10, 0);

        JobApplication rejectedApp = new JobApplication();
        rejectedApp.setId(501L);
        rejectedApp.setJob(job);
        rejectedApp.setApplicant(candidate);
        rejectedApp.setAppliedCvUrl("https://cdn.example.com/cv-1.pdf");
        rejectedApp.setStatus(JobApplicationStatus.REJECTED);
        rejectedApp.setAnonymousCode("CAND-1A2B");
        rejectedApp.setBlind(true);
        rejectedApp.setAppliedAt(appliedAt);
        rejectedApp.setSlaDeadlineAt(deadline);
        rejectedApp.setSlaOverdueAt(overdueAt);
        rejectedApp.setFirstRespondedAt(respondedAt);
        rejectedApp.setSlaMet(false);
        rejectedApp.setRejectionTags("[\"SKILL_GAP_TECHNICAL\",\"COMMUNICATION_CLARITY\"]");
        rejectedApp.setRejectionNote("Please strengthen SQL indexing fundamentals.");

        JobApplication overdueApp = new JobApplication();
        overdueApp.setId(502L);
        overdueApp.setJob(job);
        overdueApp.setApplicant(candidate);
        overdueApp.setAppliedCvUrl("https://cdn.example.com/cv-1.pdf");
        overdueApp.setStatus(JobApplicationStatus.OVERDUE);
        overdueApp.setBlind(false);
        overdueApp.setAppliedAt(appliedAt);
        overdueApp.setSlaDeadlineAt(deadline);
        overdueApp.setSlaOverdueAt(overdueAt);
        overdueApp.setSlaMet(false);

        when(appRepo.findByApplicantIdOrderByAppliedAtDesc(10L))
                .thenReturn(List.of(rejectedApp, overdueApp));

        List<CandidateApplicationResponse> responses = service.getMyApplications(10L, null);
        assertThat(responses).hasSize(2);

        CandidateApplicationResponse first = responses.get(0);
        assertThat(first.getId()).isEqualTo(501L);
        assertThat(first.getAnonymousCode()).isEqualTo("CAND-1A2B");
        assertThat(first.isBlind()).isTrue();
        assertThat(first.getSlaDeadlineAt()).isEqualTo(deadline);
        assertThat(first.getSlaOverdueAt()).isEqualTo(overdueAt);
        assertThat(first.getFirstRespondedAt()).isEqualTo(respondedAt);
        assertThat(first.getSlaMet()).isFalse();
        assertThat(first.isOverdue()).isFalse();
        assertThat(first.getRejectionTags()).containsExactly("SKILL_GAP_TECHNICAL", "COMMUNICATION_CLARITY");
        assertThat(first.getRejectionNote()).isEqualTo("Please strengthen SQL indexing fundamentals.");

        CandidateApplicationResponse second = responses.get(1);
        assertThat(second.getId()).isEqualTo(502L);
        assertThat(second.isOverdue()).isTrue();
        assertThat(second.getRejectionTags()).isEmpty();
        assertThat(second.getRejectionNote()).isNull();
    }

    // -------------------------------------------------------------------------
    // 2. First Response SLA Tracking, On-Time / Late & Double-Count Prevention
    // -------------------------------------------------------------------------

    @Test
    void pendingToShortlistedBeforeDeadlineRecordsOnTimeSlaAndSendsShortlistedNotification() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        LocalDateTime now = LocalDateTime.now();

        JobApplication app = fixture.application(50L, JobApplicationStatus.PENDING, false);
        app.setAppliedAt(now.minusHours(12));
        app.setSlaDeadlineAt(now.plusDays(5));

        when(fixture.applicationRepository.findById(50L)).thenReturn(Optional.of(app));

        fixture.service.updateApplicationStatus(fixture.job.getId(), 50L, "SHORTLISTED", fixture.recruiter.getId());

        assertThat(app.getStatus()).isEqualTo(JobApplicationStatus.SHORTLISTED);
        assertThat(app.getFirstRespondedAt()).isNotNull();
        assertThat(app.getSlaMet()).isTrue();

        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(1);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(1);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(1);
        assertThat(fixture.company.getAvgResponseHours()).isCloseTo(12.0, within(0.1));

        verify(fixture.companyRepository).save(fixture.company);
        verify(fixture.notificationService).sendNotification(
                eq(fixture.candidate),
                eq(app),
                anyString(),
                anyString(),
                eq("APPLICATION_SHORTLISTED"),
                eq(false)
        );
        verify(fixture.emailService).sendEmail(eq(fixture.candidate.getEmail()), anyString(), anyString());
    }

    @Test
    void shortlistedToAcceptedAndShortlistedToRejectedDoNotOverwriteFirstResponseOrDoubleCountMetrics() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        LocalDateTime now = LocalDateTime.now();

        JobApplication app1 = fixture.application(51L, JobApplicationStatus.PENDING, false);
        app1.setAppliedAt(now.minusHours(10));
        app1.setSlaDeadlineAt(now.plusDays(5));

        JobApplication app2 = fixture.application(52L, JobApplicationStatus.PENDING, false);
        app2.setAppliedAt(now.minusHours(20));
        app2.setSlaDeadlineAt(now.plusDays(5));

        when(fixture.applicationRepository.findById(51L)).thenReturn(Optional.of(app1));
        when(fixture.applicationRepository.findById(52L)).thenReturn(Optional.of(app2));

        // First response on app1: PENDING -> SHORTLISTED
        fixture.service.updateApplicationStatus(fixture.job.getId(), 51L, "SHORTLISTED", fixture.recruiter.getId());
        LocalDateTime app1FirstResponse = app1.getFirstRespondedAt();
        Double avgAfterFirst = fixture.company.getAvgResponseHours();
        assertThat(app1FirstResponse).isNotNull();
        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(1);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(1);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(1);

        // Second transition on app1: SHORTLISTED -> ACCEPTED must NOT overwrite or double count
        fixture.service.updateApplicationStatus(fixture.job.getId(), 51L, "ACCEPTED", fixture.recruiter.getId());
        assertThat(app1.getStatus()).isEqualTo(JobApplicationStatus.ACCEPTED);
        assertThat(app1.getFirstRespondedAt()).isEqualTo(app1FirstResponse);
        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(1);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(1);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(1);
        assertThat(fixture.company.getAvgResponseHours()).isEqualTo(avgAfterFirst);

        // First response on app2: PENDING -> SHORTLISTED
        fixture.service.updateApplicationStatus(fixture.job.getId(), 52L, "SHORTLISTED", fixture.recruiter.getId());
        LocalDateTime app2FirstResponse = app2.getFirstRespondedAt();
        Double avgAfterSecond = fixture.company.getAvgResponseHours();
        assertThat(app2FirstResponse).isNotNull();
        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(2);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(2);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(2);
        assertThat(avgAfterSecond).isCloseTo(15.0, within(0.1));

        // Second transition on app2: SHORTLISTED -> REJECTED must NOT overwrite or double count
        fixture.service.updateApplicationStatus(
                fixture.job.getId(),
                52L,
                "REJECTED",
                List.of("POSITION_FILLED"),
                "Role closed after final interview.",
                fixture.recruiter.getId());

        assertThat(app2.getStatus()).isEqualTo(JobApplicationStatus.REJECTED);
        assertThat(app2.getFirstRespondedAt()).isEqualTo(app2FirstResponse);
        assertThat(app2.getSlaMet()).isTrue();
        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(2);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(2);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(2);
        assertThat(fixture.company.getAvgResponseHours()).isEqualTo(avgAfterSecond);
    }

    @Test
    void pendingToShortlistedAfterDeadlineBeforeSchedulerMarksSlaFalseWithoutIncrementingOnTimeCount() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        LocalDateTime now = LocalDateTime.now();

        JobApplication lateApp = fixture.application(53L, JobApplicationStatus.PENDING, false);
        lateApp.setAppliedAt(now.minusDays(8));
        lateApp.setSlaDeadlineAt(now.minusHours(2));

        when(fixture.applicationRepository.findById(53L)).thenReturn(Optional.of(lateApp));

        fixture.service.updateApplicationStatus(fixture.job.getId(), 53L, "SHORTLISTED", fixture.recruiter.getId());

        assertThat(lateApp.getStatus()).isEqualTo(JobApplicationStatus.SHORTLISTED);
        assertThat(lateApp.getFirstRespondedAt()).isNotNull();
        assertThat(lateApp.getSlaMet()).isFalse();
        assertThat(fixture.company.getSlaTotalEvaluated()).isEqualTo(1);
        assertThat(fixture.company.getSlaOnTimeCount()).isEqualTo(0);
        assertThat(fixture.company.getSlaRespondedCount()).isEqualTo(1);
        assertThat(fixture.company.getSlaOverdueActiveCount()).isEqualTo(0);
        assertThat(fixture.company.isPostingBlockedBySla()).isFalse();
    }

    // -------------------------------------------------------------------------
    // 3. Rejection Tags Validation & Anti-XSS Escaping in Candidate Email
    // -------------------------------------------------------------------------

    @Test
    void rejectFailsWhenRejectionTagsMissingEmptyOrBlankOnly() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        JobApplication app = fixture.application(60L, JobApplicationStatus.PENDING, false);
        when(fixture.applicationRepository.findById(60L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 60L, "REJECTED", null, "Note", fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one rejection reason");

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 60L, "REJECTED", List.of(), "Note", fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 60L, "REJECTED", List.of("   ", "\t"), "Note", fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class);

        verify(fixture.applicationRepository, never()).save(any());
    }

    @Test
    void rejectFailsWhenRejectionTagIsNotAllowed() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        JobApplication app = fixture.application(61L, JobApplicationStatus.PENDING, false);
        when(fixture.applicationRepository.findById(61L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 61L, "REJECTED", List.of("FAKE_TAG"), null, fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("FAKE_TAG");

        verify(fixture.applicationRepository, never()).save(any());
    }

    @Test
    void rejectFailsWhenMoreThan10TagsOrNoteExceeds1000CharsAndAcceptsExactBoundaries() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        List<CategoryOption> catalogOptions = new ArrayList<>();
        List<String> elevenValidTags = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            String value = "REASON_" + i;
            CategoryOption option = new CategoryOption();
            option.setCategoryKey(CategoryKey.REJECTION_REASONS);
            option.setValue(value);
            option.setLabel("Reason Label " + i);
            option.setSortOrder(i);
            option.setActive(true);
            catalogOptions.add(option);
            if (i <= 11) {
                elevenValidTags.add(value);
            }
        }
        when(fixture.categoryOptionRepository.findByCategoryKeyAndActiveTrueOrderBySortOrderAscLabelAsc(
                CategoryKey.REJECTION_REASONS)).thenReturn(catalogOptions);

        JobApplication app = fixture.application(62L, JobApplicationStatus.PENDING, false);
        when(fixture.applicationRepository.findById(62L)).thenReturn(Optional.of(app));

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 62L, "REJECTED", elevenValidTags, null, fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10");

        String tooLongNote = "a".repeat(1001);
        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 62L, "REJECTED", List.of("REASON_1"), tooLongNote, fixture.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(ex -> assertThat(ex.getMessage()).containsAnyOf("1,000", "1000"));

        verify(fixture.applicationRepository, never()).save(any());

        // Exact boundary: 10 distinct valid tags + 1000-char note must succeed
        List<String> tenValidTags = elevenValidTags.subList(0, 10);
        String exactBoundaryNote = "b".repeat(1000);
        fixture.service.updateApplicationStatus(
                fixture.job.getId(), 62L, "REJECTED", tenValidTags, exactBoundaryNote, fixture.recruiter.getId());

        assertThat(app.getStatus()).isEqualTo(JobApplicationStatus.REJECTED);
        assertThat(app.getRejectionNote()).hasSize(1000);
        verify(fixture.applicationRepository).save(app);
    }

    @Test
    void rejectWithValidTagsAndXssPayloadSavesAndEscapesHtmlInCandidateEmail() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        CategoryOption skillGap = new CategoryOption();
        skillGap.setCategoryKey(CategoryKey.REJECTION_REASONS);
        skillGap.setValue("SKILL_GAP_TECHNICAL");
        skillGap.setLabel("Technical <Skills> Gap");
        skillGap.setActive(true);
        when(fixture.categoryOptionRepository.findByCategoryKeyAndActiveTrueOrderBySortOrderAscLabelAsc(
                CategoryKey.REJECTION_REASONS)).thenReturn(List.of(skillGap));

        JobApplication app = fixture.application(63L, JobApplicationStatus.PENDING, false);
        app.setAppliedAt(LocalDateTime.now().minusHours(6));
        app.setSlaDeadlineAt(LocalDateTime.now().plusDays(4));
        when(fixture.applicationRepository.findById(63L)).thenReturn(Optional.of(app));

        String xssNote = "<script>alert(1)</script> & \"quotes\" 'single'";
        fixture.service.updateApplicationStatus(
                fixture.job.getId(),
                63L,
                "REJECTED",
                List.of("SKILL_GAP_TECHNICAL"),
                xssNote,
                fixture.recruiter.getId());

        assertThat(app.getStatus()).isEqualTo(JobApplicationStatus.REJECTED);
        assertThat(app.getRejectionTags()).isEqualTo("[\"SKILL_GAP_TECHNICAL\"]");
        assertThat(app.getRejectionNote()).isEqualTo(xssNote);

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(fixture.emailService).sendEmail(eq(fixture.candidate.getEmail()), anyString(), bodyCaptor.capture());

        String htmlBody = bodyCaptor.getValue();
        assertThat(htmlBody)
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .contains("&amp;")
                .contains("&quot;quotes&quot;")
                .contains("&#39;single&#39;")
                .contains("Technical &lt;Skills&gt; Gap")
                .doesNotContain("<script>");
    }

    // -------------------------------------------------------------------------
    // 4. Status Transition Matrix & Zero-Leak Blind Masking
    // -------------------------------------------------------------------------

    @Test
    void blocksInvalidStatusTransitionsAccordingToStateMachine() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();

        JobApplication expiredApp = fixture.application(70L, JobApplicationStatus.EXPIRED_NO_RESPONSE, false);
        JobApplication blindReviewApp = fixture.application(71L, JobApplicationStatus.BLIND_REVIEW, true);
        JobApplication overdueBlindApp = fixture.application(72L, JobApplicationStatus.OVERDUE, true);
        JobApplication rejectedApp = fixture.application(73L, JobApplicationStatus.REJECTED, false);
        JobApplication acceptedApp = fixture.application(74L, JobApplicationStatus.ACCEPTED, false);
        JobApplication overdueNonBlindApp = fixture.application(75L, JobApplicationStatus.OVERDUE, false);

        when(fixture.applicationRepository.findById(70L)).thenReturn(Optional.of(expiredApp));
        when(fixture.applicationRepository.findById(71L)).thenReturn(Optional.of(blindReviewApp));
        when(fixture.applicationRepository.findById(72L)).thenReturn(Optional.of(overdueBlindApp));
        when(fixture.applicationRepository.findById(73L)).thenReturn(Optional.of(rejectedApp));
        when(fixture.applicationRepository.findById(74L)).thenReturn(Optional.of(acceptedApp));
        when(fixture.applicationRepository.findById(75L)).thenReturn(Optional.of(overdueNonBlindApp));

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 70L, "SHORTLISTED", fixture.recruiter.getId()))
                .isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 71L, "ACCEPTED", fixture.recruiter.getId()))
                .isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 72L, "ACCEPTED", fixture.recruiter.getId()))
                .isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 73L, "SHORTLISTED", fixture.recruiter.getId()))
                .isInstanceOf(RuntimeException.class);

        assertThatThrownBy(() -> fixture.service.updateApplicationStatus(
                fixture.job.getId(), 74L, "REJECTED", List.of("POSITION_FILLED"), null, fixture.recruiter.getId()))
                .isInstanceOf(RuntimeException.class);

        verify(fixture.applicationRepository, never()).save(any());

        // Non-blind OVERDUE -> ACCEPTED is permitted
        fixture.service.updateApplicationStatus(fixture.job.getId(), 75L, "ACCEPTED", fixture.recruiter.getId());
        assertThat(overdueNonBlindApp.getStatus()).isEqualTo(JobApplicationStatus.ACCEPTED);
        verify(fixture.applicationRepository).save(overdueNonBlindApp);
    }

    @Test
    void blindReviewToShortlistedUnmasksAutomaticallyAndGetApplicationsForJobEnforcesZeroLeakBeforeUnmask() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        JobApplication blindApp = fixture.application(80L, JobApplicationStatus.BLIND_REVIEW, true);
        blindApp.setAnonymousCode("CAND-7F3A");
        blindApp.setUnmaskedAt(null);
        blindApp.setAppliedCvUrl("https://cdn.example.com/secret-cv.pdf");
        blindApp.setAppliedAt(LocalDateTime.now().minusHours(5));
        blindApp.setSlaDeadlineAt(LocalDateTime.now().plusDays(4));

        when(fixture.applicationRepository.findByJobId(fixture.job.getId())).thenReturn(List.of(blindApp));
        when(fixture.applicationRepository.findById(80L)).thenReturn(Optional.of(blindApp));

        // Before unmasking: Zero-Leak Blind Mode
        List<CandidateApplicationResponse> maskedList = fixture.service.getApplicationsForJob(
                fixture.job.getId(), fixture.recruiter.getId());
        assertThat(maskedList).hasSize(1);
        CandidateApplicationResponse maskedDto = maskedList.get(0);
        assertThat(maskedDto.isBlind()).isTrue();
        assertThat(maskedDto.getAnonymousCode()).isEqualTo("CAND-7F3A");
        assertThat(maskedDto.getApplicantId()).isNull();
        assertThat(maskedDto.getApplicantName()).isEqualTo("CAND-7F3A");
        assertThat(maskedDto.getApplicantEmail()).isNull();
        assertThat(maskedDto.getAppliedCvUrl()).isNull();

        // Transition BLIND_REVIEW -> SHORTLISTED sets unmaskedAt automatically
        fixture.service.updateApplicationStatus(fixture.job.getId(), 80L, "SHORTLISTED", fixture.recruiter.getId());
        assertThat(blindApp.getStatus()).isEqualTo(JobApplicationStatus.SHORTLISTED);
        assertThat(blindApp.getUnmaskedAt()).isNotNull();

        // After unmasking: full candidate identity & CV returned
        List<CandidateApplicationResponse> unmaskedList = fixture.service.getApplicationsForJob(
                fixture.job.getId(), fixture.recruiter.getId());
        assertThat(unmaskedList).hasSize(1);
        CandidateApplicationResponse unmaskedDto = unmaskedList.get(0);
        assertThat(unmaskedDto.getApplicantId()).isEqualTo(fixture.candidate.getId());
        assertThat(unmaskedDto.getApplicantName())
                .isEqualTo(fixture.candidate.getFirstName() + " " + fixture.candidate.getLastName());
        assertThat(unmaskedDto.getApplicantEmail()).isEqualTo(fixture.candidate.getEmail());
        assertThat(unmaskedDto.getAppliedCvUrl()).isEqualTo("https://cdn.example.com/secret-cv.pdf");
    }

    @Test
    void blindReviewToRejectedKeepsCandidateMasked() {
        RecruiterApplicationFixture fixture = new RecruiterApplicationFixture();
        JobApplication blindApp = fixture.application(81L, JobApplicationStatus.BLIND_REVIEW, true);
        blindApp.setAnonymousCode("CAND-9E1C");
        blindApp.setUnmaskedAt(null);
        blindApp.setAppliedCvUrl("https://cdn.example.com/never-reveal.pdf");

        when(fixture.applicationRepository.findById(81L)).thenReturn(Optional.of(blindApp));
        when(fixture.applicationRepository.findByJobId(fixture.job.getId())).thenReturn(List.of(blindApp));

        fixture.service.updateApplicationStatus(
                fixture.job.getId(),
                81L,
                "REJECTED",
                List.of("INCOMPLETE_MICRO_TASK"),
                "Incomplete submission",
                fixture.recruiter.getId());

        assertThat(blindApp.getStatus()).isEqualTo(JobApplicationStatus.REJECTED);
        assertThat(blindApp.getUnmaskedAt()).isNull();

        CandidateApplicationResponse stillMasked = fixture.service
                .getApplicationsForJob(fixture.job.getId(), fixture.recruiter.getId())
                .get(0);
        assertThat(stillMasked.getApplicantId()).isNull();
        assertThat(stillMasked.getApplicantName()).isEqualTo("CAND-9E1C");
        assertThat(stillMasked.getApplicantEmail()).isNull();
        assertThat(stillMasked.getAppliedCvUrl()).isNull();
    }

    // -------------------------------------------------------------------------
    // 5. Action Gate, slaDays Validation & GlobalExceptionHandler 403 Payload
    // -------------------------------------------------------------------------

    @Test
    void createJobBlockedWhenCompanyIsPostingBlockedBySla() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        SiteConfigService siteConfigService = mock(SiteConfigService.class);

        SlaMetricsService slaMetricsService = new SlaMetricsService(companyRepo, appRepo, siteConfigService);
        RecruiterJobService recruiterJobService = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService);

        User recruiter = recruiter(30L, "blocked@acme.com");
        recruiter.setTrusted(true);
        Company company = companyFor(recruiter);
        company.setPostingBlockedBySla(true);
        company.setSlaOverdueActiveCount(4);

        when(companyRepo.findByRecruiterId(30L)).thenReturn(Optional.of(company));
        when(appRepo.findDistinctJobIdsByRecruiterIdAndStatus(30L, JobApplicationStatus.OVERDUE))
                .thenReturn(List.of(101L, 205L));
        when(siteConfigService.getSlaBlockThreshold()).thenReturn(3);

        RecruiterJobRequest request = validJobRequest("Backend Intern", 7, false);

        assertThatThrownBy(() -> recruiterJobService.createJob(recruiter, request))
                .isInstanceOf(SlaPostingBlockedException.class)
                .satisfies(ex -> {
                    SlaPostingBlockedException blocked = (SlaPostingBlockedException) ex;
                    assertThat(blocked.getOverdueJobIds()).containsExactly(101L, 205L);
                    assertThat(blocked.getOverdueApplicationCount()).isEqualTo(4);
                    assertThat(blocked.getSlaBlockThreshold()).isEqualTo(3);
                });

        verify(jobRepo, never()).save(any());
    }

    @Test
    void createJobValidatesSlaDaysBoundaries() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        SiteConfigService siteConfigService = mock(SiteConfigService.class);

        SlaMetricsService slaMetricsService = new SlaMetricsService(companyRepo, appRepo, siteConfigService);
        RecruiterJobService recruiterJobService = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService);

        User recruiter = recruiter(31L, "recruiter@acme.com");
        recruiter.setTrusted(true);
        Company company = companyFor(recruiter);

        when(companyRepo.findByRecruiterId(31L)).thenReturn(Optional.of(company));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> {
            Job saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(999L);
            }
            return saved;
        });

        assertThatThrownBy(() -> recruiterJobService.createJob(recruiter, validJobRequest("Too Short SLA", 2, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("3 and 14");

        assertThatThrownBy(() -> recruiterJobService.createJob(recruiter, validJobRequest("Too Long SLA", 15, false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("3 and 14");

        verify(jobRepo, never()).save(any());

        RecruiterJobResponse minBoundary = recruiterJobService.createJob(
                recruiter, validJobRequest("Min SLA Job", 3, true));
        assertThat(minBoundary.slaDays()).isEqualTo(3);
        assertThat(minBoundary.blindModeEnabled()).isTrue();

        RecruiterJobResponse maxBoundary = recruiterJobService.createJob(
                recruiter, validJobRequest("Max SLA Job", 14, false));
        assertThat(maxBoundary.slaDays()).isEqualTo(14);
        assertThat(maxBoundary.blindModeEnabled()).isFalse();

        RecruiterJobResponse defaultSla = recruiterJobService.createJob(
                recruiter, validJobRequest("Default SLA Job", null, null));
        assertThat(defaultSla.slaDays()).isEqualTo(7);
    }

    @Test
    void updateJobRemainsAllowedWhenCompanyIsPostingBlockedBySla() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        SiteConfigService siteConfigService = mock(SiteConfigService.class);

        SlaMetricsService slaMetricsService = new SlaMetricsService(companyRepo, appRepo, siteConfigService);
        RecruiterJobService recruiterJobService = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService);

        User recruiter = recruiter(32L, "blocked-edit@acme.com");
        recruiter.setTrusted(true);
        Company blockedCompany = companyFor(recruiter);
        blockedCompany.setPostingBlockedBySla(true);
        blockedCompany.setSlaOverdueActiveCount(5);

        Job existingJob = approvedJob(401L, recruiter, 7);
        existingJob.setLocation("123 Le Loi");

        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(401L, 32L)).thenReturn(Optional.of(existingJob));
        when(companyRepo.findByRecruiterId(32L)).thenReturn(Optional.of(blockedCompany));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        RecruiterJobRequest editRequest = validJobRequest("Updated Backend Intern", 10, true);
        RecruiterJobResponse updated = recruiterJobService.updateJob(recruiter, 401L, editRequest);

        assertThat(updated.title()).isEqualTo("Updated Backend Intern");
        assertThat(updated.slaDays()).isEqualTo(10);
        assertThat(updated.blindModeEnabled()).isTrue();
        verify(jobRepo).save(existingJob);
    }

    @Test
    void globalExceptionHandlerReturns403WithStructuredSlaPostingBlockedPayload() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        SlaPostingBlockedException exception = new SlaPostingBlockedException(
                "Posting is temporarily blocked",
                List.of(11L, 22L),
                4,
                3
        );

        ResponseEntity<Map<String, Object>> response = handler.handleSlaPostingBlockedException(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody())
                .isNotNull()
                .containsEntry("error", "Forbidden")
                .containsEntry("code", "SLA_POSTING_BLOCKED")
                .containsEntry("message", "Posting is temporarily blocked")
                .containsEntry("overdueJobIds", List.of(11L, 22L))
                .containsEntry("overdueApplicationCount", 4)
                .containsEntry("slaBlockThreshold", 3);
    }

    // -------------------------------------------------------------------------
    // 6. Batch-Loading Company SLA Metrics in JobService & SiteConfig Threshold
    // -------------------------------------------------------------------------

    @Test
    void getAvailableJobsBatchLoadsCompaniesOnceWithoutNPlusOneAndAttachesSlaMetrics() {
        JobRepository jobRepo = mock(JobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        JobService jobService = new JobService(jobRepo, userRepo, companyRepo);

        User rec1 = recruiter(101L, "r1@acme.com");
        User rec2 = recruiter(102L, "r2@beta.com");

        Company comp1 = companyFor(rec1);
        comp1.setSlaTotalEvaluated(10);
        comp1.setSlaOnTimeCount(9);
        comp1.setAvgResponseHours(18.45);
        comp1.setSlaOverdueActiveCount(0);
        comp1.setPostingBlockedBySla(false);

        Company comp2 = companyFor(rec2);
        comp2.setSlaTotalEvaluated(4);
        comp2.setSlaOnTimeCount(1);
        comp2.setAvgResponseHours(96.26);
        comp2.setSlaOverdueActiveCount(3);
        comp2.setPostingBlockedBySla(true);

        Job job1 = approvedJob(1L, rec1, 5);
        job1.setBlindModeEnabled(true);
        Job job2 = approvedJob(2L, rec1, 7);
        job2.setBlindModeEnabled(false);
        Job job3 = approvedJob(3L, rec2, 14);
        job3.setBlindModeEnabled(false);
        Job adminJob = approvedJob(4L, null, 7);

        PageRequest pageable = PageRequest.of(0, 20);
        when(jobRepo.findAvailablePublicJobs(eq(JobStatus.APPROVED), any(LocalDate.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(job1, job2, job3, adminJob), pageable, 4));
        when(companyRepo.findByRecruiterIdIn(Set.of(101L, 102L))).thenReturn(List.of(comp1, comp2));

        Page<JobResponse> page = jobService.getAvailableJobs(pageable);

        verify(companyRepo, times(1)).findByRecruiterIdIn(Set.of(101L, 102L));
        verify(companyRepo, never()).findByRecruiterId(any());

        assertThat(page.getContent()).hasSize(4);

        SlaMetricsResponse metrics1 = page.getContent().get(0).slaMetrics();
        assertThat(metrics1).isNotNull();
        assertThat(metrics1.onTimeRatePercent()).isEqualTo(90.0);
        assertThat(metrics1.avgResponseHours()).isEqualTo(18.5);
        assertThat(metrics1.totalEvaluated()).isEqualTo(10);
        assertThat(metrics1.onTimeCount()).isEqualTo(9);
        assertThat(metrics1.overdueActiveCount()).isEqualTo(0);
        assertThat(metrics1.postingBlockedBySla()).isFalse();
        assertThat(metrics1.slaDays()).isEqualTo(5);
        assertThat(metrics1.blindModeEnabled()).isTrue();

        SlaMetricsResponse metrics2 = page.getContent().get(1).slaMetrics();
        assertThat(metrics2).isNotNull();
        assertThat(metrics2.onTimeRatePercent()).isEqualTo(90.0);
        assertThat(metrics2.slaDays()).isEqualTo(7);
        assertThat(metrics2.blindModeEnabled()).isFalse();

        SlaMetricsResponse metrics3 = page.getContent().get(2).slaMetrics();
        assertThat(metrics3).isNotNull();
        assertThat(metrics3.onTimeRatePercent()).isEqualTo(25.0);
        assertThat(metrics3.avgResponseHours()).isEqualTo(96.3);
        assertThat(metrics3.overdueActiveCount()).isEqualTo(3);
        assertThat(metrics3.postingBlockedBySla()).isTrue();
        assertThat(metrics3.slaDays()).isEqualTo(14);

        SlaMetricsResponse adminMetrics = page.getContent().get(3).slaMetrics();
        assertThat(adminMetrics).isNotNull();
        assertThat(adminMetrics.onTimeRatePercent()).isNull();
        assertThat(adminMetrics.avgResponseHours()).isNull();
        assertThat(adminMetrics.totalEvaluated()).isEqualTo(0);
        assertThat(adminMetrics.slaDays()).isEqualTo(7);
    }

    @Test
    void siteConfigServiceParsesSlaBlockThresholdWithFallbackAndClamp() {
        SiteConfigRepository repo = mock(SiteConfigRepository.class);
        SiteConfigService service = new SiteConfigService(repo);

        when(repo.findById("managed-site-config")).thenReturn(Optional.empty());
        assertThat(service.getSlaBlockThreshold()).isEqualTo(SiteConfigService.DEFAULT_SLA_BLOCK_THRESHOLD);

        when(repo.findById("managed-site-config"))
                .thenReturn(Optional.of(new SiteConfig("managed-site-config", "{\"sla_block_threshold\": 5}", null, null)));
        assertThat(service.getSlaBlockThreshold()).isEqualTo(5);

        when(repo.findById("managed-site-config"))
                .thenReturn(Optional.of(new SiteConfig("managed-site-config", "{\"slaBlockThreshold\": \"4\"}", null, null)));
        assertThat(service.getSlaBlockThreshold()).isEqualTo(4);

        when(repo.findById("managed-site-config"))
                .thenReturn(Optional.of(new SiteConfig("managed-site-config", "{\"sla_block_threshold\": 0}", null, null)));
        assertThat(service.getSlaBlockThreshold()).isEqualTo(1);

        when(repo.findById("managed-site-config"))
                .thenReturn(Optional.of(new SiteConfig("managed-site-config", "{\"sla_block_threshold\": \"not-a-number\"}", null, null)));
        assertThat(service.getSlaBlockThreshold()).isEqualTo(SiteConfigService.DEFAULT_SLA_BLOCK_THRESHOLD);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static User candidateWithCv(Long id, String cvId, String cvUrl) {
        User candidate = new User();
        candidate.setId(id);
        candidate.setEmail("candidate" + id + "@example.com");
        candidate.setFirstName("An");
        candidate.setLastName("Nguyen");
        candidate.setRole(Role.CANDIDATE);
        candidate.setEmailNotificationsEnabled(true);
        CvItem cv = new CvItem();
        cv.setId(cvId);
        cv.setName("Main CV");
        cv.setUrl(cvUrl);
        candidate.setCvList(List.of(cv));
        return candidate;
    }

    private static User recruiter(Long id, String email) {
        User recruiter = new User();
        recruiter.setId(id);
        recruiter.setEmail(email);
        recruiter.setFirstName("Recruiter");
        recruiter.setLastName("Owner");
        recruiter.setRole(Role.RECRUITER);
        recruiter.setEmailNotificationsEnabled(true);
        return recruiter;
    }

    private static Company companyFor(User recruiter) {
        Company company = new Company();
        company.setId(recruiter.getId() * 10);
        company.setRecruiter(recruiter);
        company.setCompanyDisplayName("Acme Corp");
        company.setCompanyFullName("Acme Corporation");
        company.setBillingAddress("123 Le Loi");
        company.setAddresses("[{\"detail\":\"123 Le Loi\"}]");
        return company;
    }

    private static Job approvedJob(Long id, User recruiter, int slaDays) {
        Job job = new Job();
        job.setId(id);
        job.setTitle("Backend Intern");
        job.setCompany("Acme Corp");
        job.setRecruiter(recruiter);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setDeletedAt(null);
        job.setSlaDays(slaDays);
        job.setApplicationDeadline(LocalDate.now().plusDays(30));
        return job;
    }

    private static RecruiterJobRequest validJobRequest(String title, Integer slaDays, Boolean blindModeEnabled) {
        return new RecruiterJobRequest(
                title,
                "Acme Corp",
                "Recruiter Owner",
                "123 Le Loi",
                "INTERN",
                "500",
                "USD",
                "ONSITE",
                "NO_EXPERIENCE",
                LocalDate.now().plusDays(15),
                "Work on Spring Boot backend services",
                slaDays,
                blindModeEnabled
        );
    }

    private static final class RecruiterApplicationFixture {
        final RecruiterApplicationRepository recruiterAppRepo = mock(RecruiterApplicationRepository.class);
        final CompanyRepository companyRepository = mock(CompanyRepository.class);
        final UserRepository userRepository = mock(UserRepository.class);
        final JobApplicationRepository applicationRepository = mock(JobApplicationRepository.class);
        final JobRepository jobRepository = mock(JobRepository.class);
        final NotificationService notificationService = mock(NotificationService.class);
        final EmailService emailService = mock(EmailService.class);
        final RecruiterFormFieldService formFieldService = mock(RecruiterFormFieldService.class);
        final SiteConfigService siteConfigService = mock(SiteConfigService.class);
        final CategoryOptionRepository categoryOptionRepository = mock(CategoryOptionRepository.class);

        final User recruiter;
        final User candidate;
        final Company company;
        final Job job;
        final SlaMetricsService slaMetricsService;
        final RecruiterApplicationService service;

        RecruiterApplicationFixture() {
            this.recruiter = recruiter(2L, "recruiter@acme.com");
            this.candidate = candidateWithCv(7L, "cv-7", "https://cdn.example.com/cv-7.pdf");
            this.company = companyFor(recruiter);
            this.job = approvedJob(10L, recruiter, 7);

            when(siteConfigService.getSlaBlockThreshold()).thenReturn(3);
            when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(job.getId(), recruiter.getId()))
                    .thenReturn(Optional.of(job));
            when(companyRepository.findByRecruiterIdForUpdate(recruiter.getId()))
                    .thenReturn(Optional.of(company));
            when(categoryOptionRepository.findByCategoryKeyAndActiveTrueOrderBySortOrderAscLabelAsc(
                    CategoryKey.REJECTION_REASONS)).thenReturn(List.of());

            this.slaMetricsService = new SlaMetricsService(companyRepository, applicationRepository, siteConfigService);
            this.service = new RecruiterApplicationService(
                    recruiterAppRepo,
                    companyRepository,
                    userRepository,
                    applicationRepository,
                    jobRepository,
                    notificationService,
                    emailService,
                    OBJECT_MAPPER,
                    formFieldService,
                    slaMetricsService,
                    categoryOptionRepository
            );
        }

        JobApplication application(Long id, JobApplicationStatus status, boolean blind) {
            JobApplication app = new JobApplication();
            app.setId(id);
            app.setJob(job);
            app.setApplicant(candidate);
            app.setAppliedCvUrl("https://cdn.example.com/cv-7.pdf");
            app.setStatus(status);
            app.setBlind(blind);
            app.setAppliedAt(LocalDateTime.now().minusHours(8));
            app.setSlaDeadlineAt(LocalDateTime.now().plusDays(5));
            return app;
        }
    }
}
