package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.dto.MicroTaskDefenseRequest;
import com.internhiring.backend.dto.MicroTaskDefenseResponse;
import com.internhiring.backend.dto.MicroTaskOverviewResponse;
import com.internhiring.backend.dto.MicroTaskRequest;
import com.internhiring.backend.dto.MicroTaskSessionResponse;
import com.internhiring.backend.dto.MicroTaskSnapshotRequest;
import com.internhiring.backend.dto.MicroTaskSnapshotResponse;
import com.internhiring.backend.dto.MicroTaskSubmissionRecruiterResponse;
import com.internhiring.backend.dto.MicroTaskSubmitRequest;
import com.internhiring.backend.dto.MicroTaskSubmitResponse;
import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.AuthenticityLevel;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobChangeLog;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.MicroTaskFormat;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CategoryOptionRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.MicroTaskSnapshotRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MicroTaskPhase2ServiceTests {

    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().registerModule(new JavaTimeModule());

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
    // 1. Block Standard CV Apply on Blind Job
    // -------------------------------------------------------------------------

    @Test
    void applyForJobBlockedWhenJobHasBlindModeEnabled() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        JobApplicationService service = new JobApplicationService(
                appRepo, userRepo, jobRepo, jobService, notificationService, emailService);

        User candidate = candidateWithCvs(10L, List.of(cv("cv-1", "https://cdn.example.com/cv-1.pdf", true)));
        User recruiter = recruiter(20L, "hr@acme.com", true);
        Job blindJob = approvedBlindJob(100L, recruiter, 7);

        when(appRepo.existsByJobIdAndApplicantId(100L, 10L)).thenReturn(false);
        when(userRepo.findById(10L)).thenReturn(Optional.of(candidate));
        when(jobRepo.findById(100L)).thenReturn(Optional.of(blindJob));

        ApplyJobRequest request = new ApplyJobRequest();
        request.setCvId("cv-1");

        assertThatThrownBy(() -> service.applyForJob(100L, 10L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Blind Mode");

        verify(appRepo, never()).saveAndFlush(any());
        verify(notificationService, never()).sendNotification(any(), any(), anyString(), anyString(), anyString(), anyBoolean());
    }

    // -------------------------------------------------------------------------
    // 2. Job Creation, Edit Re-Moderation, Moderation View & Public Overview
    // -------------------------------------------------------------------------

    @Test
    void createJobWithBlindModeRequiresMicroTaskAndValidatesDurationBoundaries() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        RecruiterJobService service = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService, microTaskRepo);

        User rec = recruiter(30L, "rec@acme.com", true);
        Company company = companyFor(rec);
        when(companyRepo.findByRecruiterId(30L)).thenReturn(Optional.of(company));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> {
            Job saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(500L);
            }
            return saved;
        });
        when(microTaskRepo.save(any(JobMicroTask.class))).thenAnswer(inv -> {
            JobMicroTask mt = inv.getArgument(0);
            mt.setId(700L);
            return mt;
        });

        // blindModeEnabled = true with microTask = null -> IllegalArgumentException
        RecruiterJobRequest missingTaskReq = recruiterJobRequest("Blind Backend", true, null);
        assertThatThrownBy(() -> service.createJob(rec, missingTaskReq))
                .isInstanceOf(IllegalArgumentException.class);

        // durationMinutes = 9 and 46 -> IllegalArgumentException
        assertThatThrownBy(() -> service.createJob(rec, recruiterJobRequest("Too Short", true, validMicroTaskRequest(9, "Build REST API"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10 and 45");
        assertThatThrownBy(() -> service.createJob(rec, recruiterJobRequest("Too Long", true, validMicroTaskRequest(46, "Build REST API"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10 and 45");

        verify(jobRepo, never()).save(any());

        // Valid boundaries 10 and 45 succeed
        RecruiterJobResponse minResp = service.createJob(
                rec, recruiterJobRequest("Valid 10m", true, validMicroTaskRequest(10, "Design rate limiter")));
        assertThat(minResp.blindModeEnabled()).isTrue();
        assertThat(minResp.microTask()).isNotNull();
        assertThat(minResp.microTask().durationMinutes()).isEqualTo(10);

        RecruiterJobResponse maxResp = service.createJob(
                rec, recruiterJobRequest("Valid 45m", true, validMicroTaskRequest(45, "Optimize SQL query")));
        assertThat(maxResp.microTask().durationMinutes()).isEqualTo(45);
    }

    @Test
    void createJobWithBlacklistedKeywordInMicroTaskPromptRevokesTrustedAndForcesPending() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        RecruiterJobService service = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService, microTaskRepo);

        User trustedRec = recruiter(31L, "trusted@acme.com", true);
        trustedRec.setTrusted(true);
        Company company = companyFor(trustedRec);
        User moderator = recruiter(99L, "mod@system.com", false);
        moderator.setRole(Role.MODERATOR);

        when(companyRepo.findByRecruiterId(31L)).thenReturn(Optional.of(company));
        when(userRepo.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR))).thenReturn(List.of(moderator));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> {
            Job saved = inv.getArgument(0);
            saved.setId(501L);
            return saved;
        });
        when(microTaskRepo.save(any(JobMicroTask.class))).thenAnswer(inv -> inv.getArgument(0));

        RecruiterJobRequest badPromptRequest = recruiterJobRequest(
                "Clean Job Title",
                true,
                validMicroTaskRequest(20, "Ứng viên cần chuyển khoản cọc tiền 500k trước khi làm bài"));

        RecruiterJobResponse response = service.createJob(trustedRec, badPromptRequest);

        assertThat(trustedRec.isTrusted()).isFalse();
        assertThat(response.status()).isEqualTo(JobStatus.PENDING.name());
        verify(userRepo).save(trustedRec);
        verify(notificationService).sendJobNotification(eq(moderator), any(Job.class), anyString(), anyString(), eq("JOB_REVIEW_REQUEST"));
    }

    @Test
    void updateJobEditingMicroTaskPromptLogsChangeAndReModeratesApprovedJob() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        RecruiterJobService service = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService, microTaskRepo);

        User regularRec = recruiter(32L, "regular@acme.com", false);
        Company company = companyFor(regularRec);

        Job existingJob = approvedBlindJob(502L, regularRec, 7);
        existingJob.setTitle("Backend Intern");
        existingJob.setLocation("123 Le Loi");
        existingJob.setType("INTERN");
        existingJob.setDescription("Build APIs");

        JobMicroTask existingTask = jobMicroTask(existingJob, 20, "Old clean prompt", "Explain approach");

        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(502L, 32L)).thenReturn(Optional.of(existingJob));
        when(companyRepo.findByRecruiterId(32L)).thenReturn(Optional.of(company));
        when(microTaskRepo.findByJobId(502L)).thenReturn(Optional.of(existingTask));
        when(microTaskRepo.save(any(JobMicroTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR))).thenReturn(List.of());

        RecruiterJobRequest editReq = recruiterJobRequest(
                "Backend Intern",
                true,
                validMicroTaskRequest(20, "Brand new edited prompt with extra requirement"));

        RecruiterJobResponse updated = service.updateJob(regularRec, 502L, editReq);

        assertThat(updated.status()).isEqualTo(JobStatus.PENDING.name());
        assertThat(updated.microTask().prompt()).isEqualTo("Brand new edited prompt with extra requirement");

        ArgumentCaptor<JobChangeLog> logCaptor = ArgumentCaptor.forClass(JobChangeLog.class);
        verify(changeLogRepo).save(logCaptor.capture());
        assertThat(logCaptor.getValue().getChangedFields()).contains("microTaskPrompt");
        verify(notificationService).sendJobNotification(eq(regularRec), eq(existingJob), anyString(), anyString(), eq("JOB_PENDING_REVIEW"));
    }

    @Test
    void moderationServiceBatchLoadsFullMicroTasksForPendingAndAllJobs() {
        JobRepository jobRepo = mock(JobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        ModerationService moderationService = new ModerationService(
                jobRepo, userRepo, notificationService, microTaskRepo);

        User rec = recruiter(33L, "rec@acme.com", false);
        Job job1 = approvedBlindJob(601L, rec, 7);
        job1.setStatus(JobStatus.PENDING);
        Job job2 = approvedBlindJob(602L, rec, 7);
        job2.setStatus(JobStatus.PENDING);
        job2.setBlindModeEnabled(false);

        JobMicroTask task1 = jobMicroTask(job1, 25, "Secret moderation prompt", "Why did you choose HashMap?");
        task1.setEvaluationRubric("1. Correctness 50%, 2. Edge cases 50%");

        PageRequest pageable = PageRequest.of(0, 20);
        when(jobRepo.findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus.PENDING, pageable))
                .thenReturn(new PageImpl<>(List.of(job1, job2), pageable, 2));
        when(jobRepo.findAllByOrderByCreatedAtDesc(pageable))
                .thenReturn(new PageImpl<>(List.of(job1, job2), pageable, 2));
        when(microTaskRepo.findByJobIdIn(List.of(601L, 602L))).thenReturn(List.of(task1));

        Page<ModeratorJobResponse> pending = moderationService.getPendingJobs(pageable);
        Page<ModeratorJobResponse> all = moderationService.getAllJobs(pageable);

        verify(microTaskRepo, times(2)).findByJobIdIn(List.of(601L, 602L));
        verify(microTaskRepo, never()).findByJobId(any());

        ModeratorJobResponse pendingFirst = pending.getContent().get(0);
        assertThat(pendingFirst.microTask()).isNotNull();
        assertThat(pendingFirst.microTask().prompt()).isEqualTo("Secret moderation prompt");
        assertThat(pendingFirst.microTask().fallbackDefenseQuestion()).isEqualTo("Why did you choose HashMap?");
        assertThat(pendingFirst.microTask().evaluationRubric()).isEqualTo("1. Correctness 50%, 2. Edge cases 50%");
        assertThat(pending.getContent().get(1).microTask()).isNull();
        assertThat(all.getContent().get(0).microTask().prompt()).isEqualTo("Secret moderation prompt");
    }

    @Test
    void publicJobApisExposeOnlyMicroTaskOverviewWithoutLeakingPromptStarterOrRubric() throws Exception {
        JobRepository jobRepo = mock(JobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        JobService jobService = new JobService(jobRepo, userRepo, companyRepo, microTaskRepo);

        User rec = recruiter(34L, "pub@acme.com", true);
        Company company = companyFor(rec);
        Job blindJob = approvedBlindJob(701L, rec, 7);
        Job normalJob = approvedBlindJob(702L, rec, 7);
        normalJob.setBlindModeEnabled(false);

        JobMicroTask task = jobMicroTask(blindJob, 30, "TOP_SECRET_PROMPT_TEXT", "TOP_SECRET_FALLBACK_Q");
        task.setStarterCode("TOP_SECRET_STARTER_CODE");
        task.setEvaluationRubric("TOP_SECRET_RUBRIC");

        PageRequest pageable = PageRequest.of(0, 20);
        when(jobRepo.findAvailablePublicJobs(eq(JobStatus.APPROVED), any(LocalDate.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(blindJob, normalJob), pageable, 2));
        when(companyRepo.findByRecruiterIdIn(Set.of(34L))).thenReturn(List.of(company));
        when(companyRepo.findByRecruiterId(34L)).thenReturn(Optional.of(company));
        when(microTaskRepo.findByJobIdIn(Set.of(701L))).thenReturn(List.of(task));
        when(jobRepo.findByIdAndDeletedAtIsNull(701L)).thenReturn(Optional.of(blindJob));
        when(microTaskRepo.findByJobId(701L)).thenReturn(Optional.of(task));

        Page<JobResponse> listPage = jobService.getAvailableJobs(pageable);
        verify(microTaskRepo, times(1)).findByJobIdIn(Set.of(701L));

        JobResponse publicBlind = listPage.getContent().get(0);
        assertThat(publicBlind.microTask()).isNotNull();
        assertThat(publicBlind.microTask().title()).isEqualTo(task.getTitle());
        assertThat(publicBlind.microTask().taskFormat()).isEqualTo(MicroTaskFormat.CODE_EDITOR);
        assertThat(publicBlind.microTask().codeLanguage()).isEqualTo("java");
        assertThat(publicBlind.microTask().durationMinutes()).isEqualTo(30);
        assertThat(listPage.getContent().get(1).microTask()).isNull();

        JobResponse detail = jobService.getJobDetail(701L);
        assertThat(detail.microTask()).isNotNull();

        // Structural & serialized JSON guarantee: ZERO leak of prompt/starterCode/rubric/fallbackDefenseQuestion
        List<String> overviewFields = Arrays.stream(MicroTaskOverviewResponse.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertThat(overviewFields).containsExactly("title", "taskFormat", "codeLanguage", "durationMinutes");

        String serializedDetail = OBJECT_MAPPER.writeValueAsString(detail);
        assertThat(serializedDetail)
                .doesNotContain("TOP_SECRET_PROMPT_TEXT")
                .doesNotContain("TOP_SECRET_STARTER_CODE")
                .doesNotContain("TOP_SECRET_RUBRIC")
                .doesNotContain("TOP_SECRET_FALLBACK_Q");
    }

    // -------------------------------------------------------------------------
    // 3. Candidate Micro-Task Session Lifecycle (Fixed Clock)
    // -------------------------------------------------------------------------

    @Test
    void startSessionSucceedsWithoutCvCreatesBlindInProgressApplicationAndDoesNotNotifyRecruiter() {
        LocalDateTime fixedNow = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        MicroTaskFixture fx = new MicroTaskFixture(fixedNow);

        User cvLessCandidate = candidateWithCvs(50L, List.of()); // NO CV at all
        when(fx.userRepository.findById(50L)).thenReturn(Optional.of(cvLessCandidate));
        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), 50L)).thenReturn(Optional.empty());
        when(fx.applicationRepository.existsByJobIdAndAnonymousCode(eq(fx.job.getId()), anyString())).thenReturn(false);
        when(fx.applicationRepository.saveAndFlush(any(JobApplication.class))).thenAnswer(inv -> {
            JobApplication a = inv.getArgument(0);
            a.setId(801L);
            return a;
        });
        when(fx.submissionRepository.save(any(MicroTaskSubmission.class))).thenAnswer(inv -> {
            MicroTaskSubmission s = inv.getArgument(0);
            s.setId(901L);
            return s;
        });

        MicroTaskSessionResponse response = fx.service.startSession(fx.job.getId(), 50L);

        assertThat(response.applicationId()).isEqualTo(801L);
        assertThat(response.resumed()).isFalse();
        assertThat(response.status()).isEqualTo(JobApplicationStatus.IN_PROGRESS.name());
        assertThat(response.anonymousCode()).matches("^CAND-[0-9A-F]{6}$");
        assertThat(response.startedAt()).isEqualTo(fixedNow);
        assertThat(response.deadlineAt()).isEqualTo(fixedNow.plusMinutes(20));
        assertThat(response.remainingSeconds()).isEqualTo(1200L);
        assertThat(response.lastSeqNo()).isEqualTo(0);
        assertThat(response.draftContent()).isEqualTo(fx.microTask.getStarterCode());

        ArgumentCaptor<JobApplication> appCaptor = ArgumentCaptor.forClass(JobApplication.class);
        verify(fx.applicationRepository).saveAndFlush(appCaptor.capture());
        JobApplication savedApp = appCaptor.getValue();
        assertThat(savedApp.getStatus()).isEqualTo(JobApplicationStatus.IN_PROGRESS);
        assertThat(savedApp.isBlind()).isTrue();
        assertThat(savedApp.getAppliedCvUrl()).isNull();
        assertThat(savedApp.getSlaDeadlineAt()).isNull();

        verify(fx.notificationService, never()).sendNotification(any(), any(), anyString(), anyString(), anyString(), anyBoolean());
        verify(fx.emailService, never()).sendEmail(anyString(), anyString(), anyString());
    }

    @Test
    void startSessionSecondCallWhileInProgressResumesIdempotentlyAndRejectsWhenAlreadyBlindReview() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        LocalDateTime resumeTime = startedAt.plusMinutes(10);
        MicroTaskFixture fx = new MicroTaskFixture(resumeTime);

        JobApplication existingInProgress = blindApplication(802L, fx.job, fx.candidate, JobApplicationStatus.IN_PROGRESS, "CAND-112233");
        MicroTaskSubmission existingSub = submission(902L, existingInProgress, startedAt, startedAt.plusMinutes(20), "partial solution");
        MicroTaskSnapshot lastSnap = new MicroTaskSnapshot();
        lastSnap.setSeqNo(4);
        lastSnap.setContentLength(16);

        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), fx.candidate.getId()))
                .thenReturn(Optional.of(existingInProgress));
        when(fx.submissionRepository.findByApplicationId(802L)).thenReturn(Optional.of(existingSub));
        when(fx.snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(902L)).thenReturn(Optional.of(lastSnap));

        MicroTaskSessionResponse resumed = fx.service.startSession(fx.job.getId(), fx.candidate.getId());

        assertThat(resumed.resumed()).isTrue();
        assertThat(resumed.applicationId()).isEqualTo(802L);
        assertThat(resumed.anonymousCode()).isEqualTo("CAND-112233");
        assertThat(resumed.draftContent()).isEqualTo("partial solution");
        assertThat(resumed.lastSeqNo()).isEqualTo(4);
        assertThat(resumed.remainingSeconds()).isEqualTo(600L);
        verify(fx.applicationRepository, never()).saveAndFlush(any());
        verify(fx.submissionRepository, never()).save(any());

        // Already BLIND_REVIEW -> throws IllegalArgumentException (already_applied)
        existingInProgress.setStatus(JobApplicationStatus.BLIND_REVIEW);
        assertThatThrownBy(() -> fx.service.startSession(fx.job.getId(), fx.candidate.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already applied");
    }

    @Test
    void saveSnapshotVerifiesDeltaAccumulatesTelemetryIgnoresDuplicatesAndEnforces15sGrace() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        LocalDateTime deadlineAt = startedAt.plusMinutes(20);
        LocalDateTime snapTime = startedAt.plusMinutes(5);
        MicroTaskFixture fx = new MicroTaskFixture(snapTime);
        fx.microTask.setStarterCode("1234567890"); // 10 chars

        JobApplication app = blindApplication(803L, fx.job, fx.candidate, JobApplicationStatus.IN_PROGRESS, "CAND-445566");
        MicroTaskSubmission sub = submission(903L, app, startedAt, deadlineAt, "1234567890");

        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), fx.candidate.getId()))
                .thenReturn(Optional.of(app));
        when(fx.submissionRepository.findByApplicationId(803L)).thenReturn(Optional.of(sub));
        when(fx.snapshotRepository.existsBySubmissionIdAndSeqNo(903L, 1)).thenReturn(false);
        when(fx.snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(903L)).thenReturn(Optional.empty());

        String content1 = "a".repeat(90);
        MicroTaskSnapshotResponse resp1 = fx.service.saveSnapshot(
                fx.job.getId(), fx.candidate.getId(), new MicroTaskSnapshotRequest(1, content1, 1, 35, 2));

        assertThat(resp1.duplicateIgnored()).isFalse();
        assertThat(resp1.seqNo()).isEqualTo(1);
        assertThat(resp1.totalPasteEvents()).isEqualTo(1);
        assertThat(resp1.maxPasteChars()).isEqualTo(35);
        assertThat(resp1.totalTabSwitches()).isEqualTo(2);
        assertThat(sub.getContent()).isEqualTo(content1);

        ArgumentCaptor<MicroTaskSnapshot> snapCaptor = ArgumentCaptor.forClass(MicroTaskSnapshot.class);
        verify(fx.snapshotRepository).save(snapCaptor.capture());
        assertThat(snapCaptor.getValue().getDeltaChars()).isEqualTo(80); // 90 - starter(10)
        assertThat(snapCaptor.getValue().getContentLength()).isEqualTo(90);

        // Duplicate seqNo = 1 -> duplicateIgnored = true
        when(fx.snapshotRepository.existsBySubmissionIdAndSeqNo(903L, 1)).thenReturn(true);
        MicroTaskSnapshotResponse dupResp = fx.service.saveSnapshot(
                fx.job.getId(), fx.candidate.getId(), new MicroTaskSnapshotRequest(1, "other", 5, 500, 9));
        assertThat(dupResp.duplicateIgnored()).isTrue();
        assertThat(dupResp.totalPasteEvents()).isEqualTo(1);
        assertThat(dupResp.maxPasteChars()).isEqualTo(35);
        assertThat(dupResp.totalTabSwitches()).isEqualTo(2);
        verify(fx.snapshotRepository, times(1)).save(any());

        // Past deadlineAt + 15s (at +16s) -> deadline_passed
        MicroTaskFixture lateFx = new MicroTaskFixture(deadlineAt.plusSeconds(16));
        when(lateFx.applicationRepository.findByJobIdAndApplicantId(lateFx.job.getId(), lateFx.candidate.getId()))
                .thenReturn(Optional.of(app));
        when(lateFx.submissionRepository.findByApplicationId(803L)).thenReturn(Optional.of(sub));

        assertThatThrownBy(() -> lateFx.service.saveSnapshot(
                lateFx.job.getId(), lateFx.candidate.getId(), new MicroTaskSnapshotRequest(2, content1 + "x", 0, 0, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void submitTaskCreatesSyntheticSnapshotToCatchPasteThenSubmitAndHidesAuthenticityFromCandidate() throws Exception {
        LocalDateTime startedAt = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        LocalDateTime submitTime = startedAt.plusMinutes(10); // 50% elapsed -> isolates LARGE_PASTE_BURST
        MicroTaskFixture fx = new MicroTaskFixture(submitTime);
        fx.microTask.setStarterCode("");

        JobApplication app = blindApplication(804L, fx.job, fx.candidate, JobApplicationStatus.IN_PROGRESS, "CAND-A1B2C3");
        MicroTaskSubmission sub = submission(904L, app, startedAt, startedAt.plusMinutes(20), "");

        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), fx.candidate.getId()))
                .thenReturn(Optional.of(app));
        when(fx.submissionRepository.findByApplicationId(804L)).thenReturn(Optional.of(sub));
        when(fx.snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(904L)).thenReturn(Optional.empty());
        when(fx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(904L)).thenReturn(List.of());

        String pastedSolution = "p".repeat(600);
        MicroTaskSubmitResponse response = fx.service.submitTask(
                fx.job.getId(), fx.candidate.getId(), new MicroTaskSubmitRequest(pastedSolution, 0, 0, 0));

        // Synthetic snapshot seqNo=1 with deltaChars=600 saved
        ArgumentCaptor<MicroTaskSnapshot> snapCaptor = ArgumentCaptor.forClass(MicroTaskSnapshot.class);
        verify(fx.snapshotRepository).save(snapCaptor.capture());
        assertThat(snapCaptor.getValue().getSeqNo()).isEqualTo(1);
        assertThat(snapCaptor.getValue().getDeltaChars()).isEqualTo(600);

        // Authenticity analyzer caught LARGE_PASTE_BURST -> LOW
        assertThat(sub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(sub.getAuthenticityFlags()).contains(AuthenticityAnalyzer.FLAG_LARGE_PASTE_BURST);
        assertThat(app.getStatus()).isEqualTo(JobApplicationStatus.AWAITING_DEFENSE);
        assertThat(response.defenseSource()).isEqualTo(DefenseSource.RECRUITER_FALLBACK);
        assertThat(response.defenseQuestion()).isEqualTo(fx.microTask.getFallbackDefenseQuestion());
        assertThat(response.defenseDeadlineAt()).isEqualTo(submitTime.plusSeconds(65));
        assertThat(response.defenseRemainingSeconds()).isEqualTo(65L);

        // Candidate response MUST NOT expose authenticityLevel or authenticityFlags
        String json = OBJECT_MAPPER.writeValueAsString(response);
        assertThat(json)
                .doesNotContain("authenticityLevel")
                .doesNotContain("authenticityFlags")
                .doesNotContain("LARGE_PASTE_BURST");
    }

    @Test
    void submitTaskIsIdempotentWhenAlreadyAwaitingDefense() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 1, 10, 10, 20);
        MicroTaskFixture fx = new MicroTaskFixture(now);

        JobApplication app = blindApplication(805L, fx.job, fx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-D4E5F6");
        MicroTaskSubmission sub = submission(905L, app, now.minusMinutes(10), now.plusMinutes(10), "solution");
        sub.setSubmittedAt(now.minusSeconds(20));
        sub.setDefenseQuestion("Why O(n log n)?");
        sub.setDefenseSource(DefenseSource.RECRUITER_FALLBACK);
        sub.setDefenseStartedAt(now.minusSeconds(20));
        sub.setDefenseDeadlineAt(now.plusSeconds(45));

        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), fx.candidate.getId()))
                .thenReturn(Optional.of(app));
        when(fx.submissionRepository.findByApplicationId(805L)).thenReturn(Optional.of(sub));

        MicroTaskSubmitResponse response = fx.service.submitTask(
                fx.job.getId(), fx.candidate.getId(), new MicroTaskSubmitRequest("ignored", 0, 0, 0));

        assertThat(response.status()).isEqualTo(JobApplicationStatus.AWAITING_DEFENSE.name());
        assertThat(response.defenseQuestion()).isEqualTo("Why O(n log n)?");
        assertThat(response.defenseRemainingSeconds()).isEqualTo(45L);
        verify(fx.submissionRepository, never()).save(any());
        verify(fx.applicationRepository, never()).save(any());
    }

    @Test
    void submitDefenseOnTimeTransitionsToBlindReviewStartsSlaAndSendsZeroLeakRecruiterAlerts() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        LocalDateTime submitTime = startedAt.plusMinutes(10);
        LocalDateTime defenseTime = submitTime.plusSeconds(30); // within 65s
        MicroTaskFixture fx = new MicroTaskFixture(defenseTime);
        fx.job.setSlaDays(5);

        JobApplication app = blindApplication(806L, fx.job, fx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-99AABB");
        MicroTaskSubmission sub = submission(906L, app, startedAt, startedAt.plusMinutes(20), "clean incremental answer");
        sub.setSubmittedAt(submitTime);
        sub.setDefenseStartedAt(submitTime);
        sub.setDefenseDeadlineAt(submitTime.plusSeconds(65));

        MicroTaskSnapshot s1 = new MicroTaskSnapshot();
        s1.setSeqNo(1);
        s1.setDeltaChars(24);
        s1.setContentLength(24);

        when(fx.applicationRepository.findByJobIdAndApplicantId(fx.job.getId(), fx.candidate.getId()))
                .thenReturn(Optional.of(app));
        when(fx.submissionRepository.findByApplicationId(806L)).thenReturn(Optional.of(sub));
        when(fx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(906L)).thenReturn(List.of(s1));

        MicroTaskDefenseResponse resp = fx.service.submitDefense(
                fx.job.getId(), fx.candidate.getId(), new MicroTaskDefenseRequest("Used binary search for O(log n) lookup."));

        assertThat(resp.status()).isEqualTo(JobApplicationStatus.BLIND_REVIEW.name());
        assertThat(resp.defenseMissed()).isFalse();
        assertThat(resp.slaDeadlineAt()).isEqualTo(defenseTime.plusDays(5));
        assertThat(sub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(sub.getDefenseAnswer()).isEqualTo("Used binary search for O(log n) lookup.");
        assertThat(app.getStatus()).isEqualTo(JobApplicationStatus.BLIND_REVIEW);
        assertThat(app.getSlaDeadlineAt()).isEqualTo(defenseTime.plusDays(5));

        // Zero-Leak verification on recruiter notification & email
        ArgumentCaptor<String> notifTitle = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> notifDesc = ArgumentCaptor.forClass(String.class);
        verify(fx.notificationService).sendNotification(
                eq(fx.recruiter), eq(app), notifTitle.capture(), notifDesc.capture(), eq("NEW_BLIND_APPLICATION"), eq(false));

        String notifCombined = notifTitle.getValue() + " | " + notifDesc.getValue();
        assertThat(notifCombined).contains("CAND-99AABB").contains(fx.job.getTitle());
        assertZeroCandidatePii(notifCombined, fx.candidate);

        ArgumentCaptor<String> emailSubject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> emailBody = ArgumentCaptor.forClass(String.class);
        verify(fx.emailService).sendEmail(eq(fx.recruiter.getEmail()), emailSubject.capture(), emailBody.capture());

        String emailCombined = emailSubject.getValue() + " | " + emailBody.getValue();
        assertThat(emailCombined).contains("CAND-99AABB").contains(fx.job.getTitle());
        assertZeroCandidatePii(emailCombined, fx.candidate);
    }

    @Test
    void submitDefenseLateOrBlankFlagsDefenseMissedLowAndStillStartsSlaInBlindReview() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 8, 1, 10, 0, 0);
        LocalDateTime submitTime = startedAt.plusMinutes(10);
        LocalDateTime defenseDeadline = submitTime.plusSeconds(65);

        // Case A: 1 second past defense deadline (66s)
        MicroTaskFixture lateFx = new MicroTaskFixture(defenseDeadline.plusSeconds(1));
        lateFx.job.setSlaDays(7);
        JobApplication lateApp = blindApplication(807L, lateFx.job, lateFx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-LATE01");
        MicroTaskSubmission lateSub = submission(907L, lateApp, startedAt, startedAt.plusMinutes(20), "good code");
        lateSub.setSubmittedAt(submitTime);
        lateSub.setDefenseDeadlineAt(defenseDeadline);

        when(lateFx.applicationRepository.findByJobIdAndApplicantId(lateFx.job.getId(), lateFx.candidate.getId()))
                .thenReturn(Optional.of(lateApp));
        when(lateFx.submissionRepository.findByApplicationId(807L)).thenReturn(Optional.of(lateSub));
        when(lateFx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(907L)).thenReturn(List.of());

        MicroTaskDefenseResponse lateResp = lateFx.service.submitDefense(
                lateFx.job.getId(), lateFx.candidate.getId(), new MicroTaskDefenseRequest("My late explanation"));

        assertThat(lateResp.defenseMissed()).isTrue();
        assertThat(lateResp.status()).isEqualTo(JobApplicationStatus.BLIND_REVIEW.name());
        assertThat(lateResp.slaDeadlineAt()).isEqualTo(defenseDeadline.plusSeconds(1).plusDays(7));
        assertThat(lateSub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(lateSub.getAuthenticityFlags()).contains(AuthenticityAnalyzer.FLAG_DEFENSE_MISSED);

        // Case B: on time, blank answer
        MicroTaskFixture blankFx = new MicroTaskFixture(submitTime.plusSeconds(20));
        blankFx.job.setSlaDays(4);
        JobApplication blankApp = blindApplication(808L, blankFx.job, blankFx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-BLNK01");
        MicroTaskSubmission blankSub = submission(908L, blankApp, startedAt, startedAt.plusMinutes(20), "good code");
        blankSub.setSubmittedAt(submitTime);
        blankSub.setDefenseDeadlineAt(defenseDeadline);

        when(blankFx.applicationRepository.findByJobIdAndApplicantId(blankFx.job.getId(), blankFx.candidate.getId()))
                .thenReturn(Optional.of(blankApp));
        when(blankFx.submissionRepository.findByApplicationId(808L)).thenReturn(Optional.of(blankSub));
        when(blankFx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(908L)).thenReturn(List.of());

        MicroTaskDefenseResponse blankResp = blankFx.service.submitDefense(
                blankFx.job.getId(), blankFx.candidate.getId(), new MicroTaskDefenseRequest("   "));

        assertThat(blankResp.defenseMissed()).isTrue();
        assertThat(blankResp.status()).isEqualTo(JobApplicationStatus.BLIND_REVIEW.name());
        assertThat(blankResp.slaDeadlineAt()).isEqualTo(submitTime.plusSeconds(20).plusDays(4));
        assertThat(blankSub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(blankSub.getAuthenticityFlags()).contains(AuthenticityAnalyzer.FLAG_DEFENSE_MISSED);
    }

    // -------------------------------------------------------------------------
    // 4. Recruiter Listing Filter, Blind Submission View & Auto-Unmask Default CV
    // -------------------------------------------------------------------------

    @Test
    void getApplicationsForJobFiltersOutNotReadyStatusesAttachesSummaryAndEnforcesZeroLeak() {
        RecruiterApplicationRepository recAppRepo = mock(RecruiterApplicationRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);
        RecruiterFormFieldService formFieldService = mock(RecruiterFormFieldService.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        CategoryOptionRepository categoryRepo = mock(CategoryOptionRepository.class);
        MicroTaskSubmissionRepository subRepo = mock(MicroTaskSubmissionRepository.class);

        RecruiterApplicationService service = new RecruiterApplicationService(
                recAppRepo, companyRepo, userRepo, appRepo, jobRepo, notificationService, emailService,
                OBJECT_MAPPER, formFieldService, slaMetricsService, categoryRepo, subRepo);

        User rec = recruiter(40L, "rec@acme.com", true);
        User cand = sensitiveCandidate(41L);
        Job job = approvedBlindJob(400L, rec, 7);

        JobApplication inProgress = blindApplication(1L, job, cand, JobApplicationStatus.IN_PROGRESS, "CAND-000001");
        JobApplication awaitingDef = blindApplication(2L, job, cand, JobApplicationStatus.AWAITING_DEFENSE, "CAND-000002");
        JobApplication blindReview = blindApplication(3L, job, cand, JobApplicationStatus.BLIND_REVIEW, "CAND-000003");
        JobApplication shortlisted = blindApplication(4L, job, cand, JobApplicationStatus.SHORTLISTED, "CAND-000004");
        shortlisted.setUnmaskedAt(LocalDateTime.of(2026, 8, 2, 9, 0));
        shortlisted.setAppliedCvUrl("https://cdn.example.com/default-cv.pdf");

        MicroTaskSubmission blindSub = submission(30L, blindReview, LocalDateTime.of(2026, 8, 1, 9, 0),
                LocalDateTime.of(2026, 8, 1, 9, 20), "answer");
        blindSub.setSubmittedAt(LocalDateTime.of(2026, 8, 1, 9, 15));
        blindSub.setAuthenticityLevel(AuthenticityLevel.MEDIUM);
        blindSub.setAuthenticityFlags("[\"FREQUENT_TAB_SWITCH\"]");
        blindSub.setDefenseAnswer("My explanation");
        blindSub.setTotalPasteEvents(1);
        blindSub.setMaxPasteChars(40);
        blindSub.setTotalTabSwitches(6);

        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(400L, 40L)).thenReturn(Optional.of(job));
        when(appRepo.findByJobId(400L)).thenReturn(List.of(inProgress, awaitingDef, blindReview, shortlisted));
        when(subRepo.findByApplicationIdIn(List.of(3L, 4L))).thenReturn(List.of(blindSub));

        List<CandidateApplicationResponse> list = service.getApplicationsForJob(400L, 40L);

        assertThat(list).hasSize(2);
        assertThat(list).extracting(CandidateApplicationResponse::getId).containsExactly(3L, 4L);

        CandidateApplicationResponse masked = list.get(0);
        assertThat(masked.getApplicantId()).isNull();
        assertThat(masked.getApplicantName()).isEqualTo("CAND-000003");
        assertThat(masked.getApplicantEmail()).isNull();
        assertThat(masked.getAppliedCvUrl()).isNull();
        assertThat(masked.getMicroTaskSummary()).isNotNull();
        assertThat(masked.getMicroTaskSummary().authenticityLevel()).isEqualTo(AuthenticityLevel.MEDIUM);
        assertThat(masked.getMicroTaskSummary().authenticityFlags()).containsExactly("FREQUENT_TAB_SWITCH");
        assertThat(masked.getMicroTaskSummary().defenseAnswered()).isTrue();
        assertThat(masked.getMicroTaskSummary().totalTabSwitches()).isEqualTo(6);

        CandidateApplicationResponse unmasked = list.get(1);
        assertThat(unmasked.getApplicantId()).isEqualTo(41L);
        assertThat(unmasked.getApplicantEmail()).isEqualTo(cand.getEmail());
        assertThat(unmasked.getAppliedCvUrl()).isEqualTo("https://cdn.example.com/default-cv.pdf");
    }

    @Test
    void getSubmissionForRecruiterBlocksNotReadyMasksPiiBeforeUnmaskAndRevealsAfterUnmask() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 2, 10, 0, 0);
        MicroTaskFixture fx = new MicroTaskFixture(now);
        fx.microTask.setEvaluationRubric("Rubric criteria");

        JobApplication inProgressApp = blindApplication(820L, fx.job, fx.candidate, JobApplicationStatus.IN_PROGRESS, "CAND-INP001");
        JobApplication awaitingDefApp = blindApplication(821L, fx.job, fx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-AWD001");
        JobApplication blindApp = blindApplication(822L, fx.job, fx.candidate, JobApplicationStatus.BLIND_REVIEW, "CAND-BLD001");
        blindApp.setAppliedCvUrl("https://cdn.example.com/secret-cv.pdf");
        blindApp.setUnmaskedAt(null);

        MicroTaskSubmission sub = submission(922L, blindApp, now.minusHours(2), now.minusHours(1), "public class Sol {}");
        sub.setSubmittedAt(now.minusMinutes(90));
        sub.setAuthenticityLevel(AuthenticityLevel.HIGH);
        sub.setAuthenticityFlags("[]");
        sub.setDefenseQuestion("Why immutable?");
        sub.setDefenseSource(DefenseSource.RECRUITER_FALLBACK);
        sub.setDefenseAnswer("Thread safety");

        MicroTaskSnapshot snap = new MicroTaskSnapshot();
        snap.setSeqNo(1);
        snap.setCapturedAt(now.minusMinutes(100));
        snap.setContentLength(19);
        snap.setDeltaChars(19);
        snap.setContentSnapshot("public class Sol {}");

        when(fx.jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(fx.job.getId(), fx.recruiter.getId()))
                .thenReturn(Optional.of(fx.job));
        when(fx.applicationRepository.findById(820L)).thenReturn(Optional.of(inProgressApp));
        when(fx.applicationRepository.findById(821L)).thenReturn(Optional.of(awaitingDefApp));
        when(fx.applicationRepository.findById(822L)).thenReturn(Optional.of(blindApp));
        when(fx.submissionRepository.findByApplicationId(822L)).thenReturn(Optional.of(sub));
        when(fx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(922L)).thenReturn(List.of(snap));

        // Blocked while IN_PROGRESS or AWAITING_DEFENSE
        assertThatThrownBy(() -> fx.service.getSubmissionForRecruiter(fx.job.getId(), 820L, fx.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not yet ready");
        assertThatThrownBy(() -> fx.service.getSubmissionForRecruiter(fx.job.getId(), 821L, fx.recruiter.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not yet ready");

        // Blind view: full work + telemetry + snapshots, ZERO PII
        MicroTaskSubmissionRecruiterResponse maskedResp =
                fx.service.getSubmissionForRecruiter(fx.job.getId(), 822L, fx.recruiter.getId());
        assertThat(maskedResp.anonymousCode()).isEqualTo("CAND-BLD001");
        assertThat(maskedResp.blind()).isTrue();
        assertThat(maskedResp.unmasked()).isFalse();
        assertThat(maskedResp.applicantId()).isNull();
        assertThat(maskedResp.applicantName()).isNull();
        assertThat(maskedResp.applicantEmail()).isNull();
        assertThat(maskedResp.applicantPhone()).isNull();
        assertThat(maskedResp.applicantAvatarUrl()).isNull();
        assertThat(maskedResp.appliedCvUrl()).isNull();
        assertThat(maskedResp.content()).isEqualTo("public class Sol {}");
        assertThat(maskedResp.defenseAnswer()).isEqualTo("Thread safety");
        assertThat(maskedResp.evaluationRubric()).isEqualTo("Rubric criteria");
        assertThat(maskedResp.snapshots()).hasSize(1);

        // After unmasking: full PII & CV revealed
        blindApp.setUnmaskedAt(now);
        blindApp.setStatus(JobApplicationStatus.SHORTLISTED);
        MicroTaskSubmissionRecruiterResponse unmaskedResp =
                fx.service.getSubmissionForRecruiter(fx.job.getId(), 822L, fx.recruiter.getId());
        assertThat(unmaskedResp.unmasked()).isTrue();
        assertThat(unmaskedResp.applicantId()).isEqualTo(fx.candidate.getId());
        assertThat(unmaskedResp.applicantName()).contains(fx.candidate.getFirstName());
        assertThat(unmaskedResp.applicantEmail()).isEqualTo(fx.candidate.getEmail());
        assertThat(unmaskedResp.applicantPhone()).isEqualTo(fx.candidate.getPhoneNumber());
        assertThat(unmaskedResp.applicantAvatarUrl()).isEqualTo(fx.candidate.getAvatarUrl());
        assertThat(unmaskedResp.appliedCvUrl()).isEqualTo("https://cdn.example.com/secret-cv.pdf");
    }

    @Test
    void shortlistingBlindApplicationWithoutCvAutoUnmasksAndAttachesDefaultCv() {
        RecruiterApplicationRepository recAppRepo = mock(RecruiterApplicationRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);
        RecruiterFormFieldService formFieldService = mock(RecruiterFormFieldService.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        CategoryOptionRepository categoryRepo = mock(CategoryOptionRepository.class);
        MicroTaskSubmissionRepository subRepo = mock(MicroTaskSubmissionRepository.class);

        RecruiterApplicationService service = new RecruiterApplicationService(
                recAppRepo, companyRepo, userRepo, appRepo, jobRepo, notificationService, emailService,
                OBJECT_MAPPER, formFieldService, slaMetricsService, categoryRepo, subRepo);

        User rec = recruiter(42L, "rec@acme.com", true);
        Job job = approvedBlindJob(402L, rec, 7);
        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(402L, 42L)).thenReturn(Optional.of(job));

        // Case 1: Candidate has multiple CVs, 2nd one is marked isDefault=true
        User candWithDefault = candidateWithCvs(43L, List.of(
                cv("cv-old", "https://cdn.example.com/old-cv.pdf", false),
                cv("cv-def", "https://cdn.example.com/default-cv.pdf", true)
        ));
        JobApplication blindNoCv = blindApplication(430L, job, candWithDefault, JobApplicationStatus.BLIND_REVIEW, "CAND-CV0001");
        blindNoCv.setAppliedCvUrl(null);
        blindNoCv.setUnmaskedAt(null);
        when(appRepo.findById(430L)).thenReturn(Optional.of(blindNoCv));

        service.updateApplicationStatus(402L, 430L, "SHORTLISTED", 42L);

        assertThat(blindNoCv.getStatus()).isEqualTo(JobApplicationStatus.SHORTLISTED);
        assertThat(blindNoCv.getUnmaskedAt()).isNotNull();
        assertThat(blindNoCv.getAppliedCvUrl()).isEqualTo("https://cdn.example.com/default-cv.pdf");

        // Case 2: Candidate has CVs but none marked isDefault -> falls back to first non-blank CV
        User candFallback = candidateWithCvs(44L, List.of(
                cv("cv-first", "https://cdn.example.com/first-cv.pdf", false)
        ));
        JobApplication blindFallback = blindApplication(431L, job, candFallback, JobApplicationStatus.BLIND_REVIEW, "CAND-CV0002");
        blindFallback.setAppliedCvUrl(null);
        when(appRepo.findById(431L)).thenReturn(Optional.of(blindFallback));

        service.updateApplicationStatus(402L, 431L, "SHORTLISTED", 42L);
        assertThat(blindFallback.getUnmaskedAt()).isNotNull();
        assertThat(blindFallback.getAppliedCvUrl()).isEqualTo("https://cdn.example.com/first-cv.pdf");

        // Case 3: Candidate has no CV at all -> unmaskedAt set, appliedCvUrl stays null without error
        User candNoCv = candidateWithCvs(45L, List.of());
        JobApplication blindStillNoCv = blindApplication(432L, job, candNoCv, JobApplicationStatus.BLIND_REVIEW, "CAND-CV0003");
        blindStillNoCv.setAppliedCvUrl(null);
        when(appRepo.findById(432L)).thenReturn(Optional.of(blindStillNoCv));

        service.updateApplicationStatus(402L, 432L, "SHORTLISTED", 42L);
        assertThat(blindStillNoCv.getUnmaskedAt()).isNotNull();
        assertThat(blindStillNoCv.getAppliedCvUrl()).isNull();
    }

    // -------------------------------------------------------------------------
    // 5. Abandoned Session Cleanup & Scheduler Integration
    // -------------------------------------------------------------------------

    @Test
    void finalizeAbandonedInProgressAndAwaitingDefenseSessionsAutoFinalizeWithZeroLeak() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 5, 15, 0, 0);
        MicroTaskFixture fx = new MicroTaskFixture(now);
        fx.job.setSlaDays(6);

        // Abandoned IN_PROGRESS (deadline was 6 minutes ago, past 5m grace)
        JobApplication abInProgressApp = blindApplication(850L, fx.job, fx.candidate, JobApplicationStatus.IN_PROGRESS, "CAND-ABIN01");
        LocalDateTime inProgDeadline = now.minusMinutes(6);
        MicroTaskSubmission abInProgressSub = submission(950L, abInProgressApp, inProgDeadline.minusMinutes(20), inProgDeadline, "draft work");

        // Abandoned AWAITING_DEFENSE (defenseDeadline was 3 minutes ago, past 2m grace)
        JobApplication abDefenseApp = blindApplication(851L, fx.job, fx.candidate, JobApplicationStatus.AWAITING_DEFENSE, "CAND-ABDF02");
        LocalDateTime defDeadline = now.minusMinutes(3);
        MicroTaskSubmission abDefenseSub = submission(951L, abDefenseApp, now.minusMinutes(25), now.minusMinutes(5), "submitted work");
        abDefenseSub.setSubmittedAt(now.minusMinutes(5));
        abDefenseSub.setDefenseDeadlineAt(defDeadline);

        when(fx.submissionRepository.findAbandonedInProgressSubmissions(
                JobApplicationStatus.IN_PROGRESS, now.minusMinutes(5)))
                .thenReturn(List.of(abInProgressSub));
        when(fx.submissionRepository.findAbandonedAwaitingDefenseSubmissions(
                JobApplicationStatus.AWAITING_DEFENSE, now.minusMinutes(2)))
                .thenReturn(List.of(abDefenseSub));
        when(fx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(950L)).thenReturn(List.of());
        when(fx.snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(951L)).thenReturn(List.of());

        fx.service.finalizeAbandonedSessions(now);

        // Verify abandoned IN_PROGRESS finalized
        assertThat(abInProgressApp.getStatus()).isEqualTo(JobApplicationStatus.BLIND_REVIEW);
        assertThat(abInProgressApp.getSlaDeadlineAt()).isEqualTo(now.plusDays(6));
        assertThat(abInProgressSub.getSubmittedAt()).isEqualTo(inProgDeadline);
        assertThat(abInProgressSub.getDefenseSource()).isEqualTo(DefenseSource.RECRUITER_FALLBACK);
        assertThat(abInProgressSub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(abInProgressSub.getAuthenticityFlags()).contains(AuthenticityAnalyzer.FLAG_DEFENSE_MISSED);

        // Verify abandoned AWAITING_DEFENSE finalized
        assertThat(abDefenseApp.getStatus()).isEqualTo(JobApplicationStatus.BLIND_REVIEW);
        assertThat(abDefenseApp.getSlaDeadlineAt()).isEqualTo(now.plusDays(6));
        assertThat(abDefenseSub.getAuthenticityLevel()).isEqualTo(AuthenticityLevel.LOW);
        assertThat(abDefenseSub.getAuthenticityFlags()).contains(AuthenticityAnalyzer.FLAG_DEFENSE_MISSED);

        // Verify Zero-Leak notifications sent to recruiter for both
        ArgumentCaptor<String> recNotifDesc = ArgumentCaptor.forClass(String.class);
        verify(fx.notificationService, times(2)).sendNotification(
                eq(fx.recruiter), any(JobApplication.class), anyString(), recNotifDesc.capture(),
                eq("NEW_BLIND_APPLICATION"), eq(false));
        assertThat(recNotifDesc.getAllValues().get(0)).contains("CAND-ABIN01");
        assertThat(recNotifDesc.getAllValues().get(1)).contains("CAND-ABDF02");
        for (String desc : recNotifDesc.getAllValues()) {
            assertZeroCandidatePii(desc, fx.candidate);
        }

        // Verify Zero-Leak emails sent to recruiter for both
        ArgumentCaptor<String> recEmailBody = ArgumentCaptor.forClass(String.class);
        verify(fx.emailService, times(2)).sendEmail(eq(fx.recruiter.getEmail()), anyString(), recEmailBody.capture());
        for (String body : recEmailBody.getAllValues()) {
            assertZeroCandidatePii(body, fx.candidate);
        }

        // Verify MICRO_TASK_AUTO_SUBMITTED sent to candidate for both
        verify(fx.notificationService, times(2)).sendNotification(
                eq(fx.candidate), any(JobApplication.class), anyString(), anyString(),
                eq("MICRO_TASK_AUTO_SUBMITTED"), eq(true));
    }

    @Test
    void slaMonitorSchedulerRunsAbandonedSessionCleanupBeforeSlaMonitoringStages() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        NotificationService notificationService = mock(NotificationService.class);
        MicroTaskService microTaskService = mock(MicroTaskService.class);

        when(appRepo.findApplicationsNeedingSlaReminder(anyList(), any(), any())).thenReturn(List.of());
        when(appRepo.findApplicationsPastSlaDeadline(anyList(), any())).thenReturn(List.of());
        when(appRepo.findOverdueApplicationsPastGrace(any(), any())).thenReturn(List.of());

        SlaMonitorSchedulerService scheduler = new SlaMonitorSchedulerService(
                appRepo, slaMetricsService, notificationService, 24L, 7L, microTaskService);

        LocalDateTime now = LocalDateTime.of(2026, 8, 5, 16, 0, 0);
        scheduler.runSlaMonitor(now);

        InOrder order = inOrder(microTaskService, appRepo);
        order.verify(microTaskService).finalizeAbandonedSessions(now);
        order.verify(appRepo).findApplicationsNeedingSlaReminder(anyList(), eq(now), eq(now.plusHours(24)));
        order.verify(appRepo).findApplicationsPastSlaDeadline(anyList(), eq(now));
        order.verify(appRepo).findOverdueApplicationsPastGrace(eq(JobApplicationStatus.OVERDUE), eq(now.minusDays(7)));
    }

    // -------------------------------------------------------------------------
    // Helpers & Fixture
    // -------------------------------------------------------------------------

    private static void assertZeroCandidatePii(String content, User candidate) {
        assertThat(content)
                .doesNotContain(candidate.getFirstName())
                .doesNotContain(candidate.getLastName())
                .doesNotContain(candidate.getEmail())
                .doesNotContain(candidate.getPhoneNumber());
        if (candidate.getCvList() != null) {
            for (CvItem cv : candidate.getCvList()) {
                if (cv.getUrl() != null) {
                    assertThat(content).doesNotContain(cv.getUrl());
                }
            }
        }
    }

    private static CvItem cv(String id, String url, boolean isDefault) {
        CvItem item = new CvItem();
        item.setId(id);
        item.setName(id);
        item.setUrl(url);
        item.setIsDefault(isDefault);
        return item;
    }

    private static User candidateWithCvs(Long id, List<CvItem> cvList) {
        User u = new User();
        u.setId(id);
        u.setFirstName("HiddenFirst" + id);
        u.setLastName("HiddenLast" + id);
        u.setEmail("hidden.cand." + id + "@university.edu");
        u.setPhoneNumber("0912345" + id);
        u.setAvatarUrl("https://cdn.example.com/avatar-" + id + ".png");
        u.setRole(Role.CANDIDATE);
        u.setEmailNotificationsEnabled(true);
        u.setCvList(cvList);
        return u;
    }

    private static User sensitiveCandidate(Long id) {
        return candidateWithCvs(id, List.of(cv("cv-secret", "https://cdn.example.com/secret-cv-" + id + ".pdf", true)));
    }

    private static User recruiter(Long id, String email, boolean trusted) {
        User u = new User();
        u.setId(id);
        u.setFirstName("Recruiter");
        u.setLastName("Manager");
        u.setEmail(email);
        u.setRole(Role.RECRUITER);
        u.setTrusted(trusted);
        u.setEmailNotificationsEnabled(true);
        return u;
    }

    private static Company companyFor(User recruiter) {
        Company c = new Company();
        c.setId(recruiter.getId() * 10);
        c.setRecruiter(recruiter);
        c.setCompanyDisplayName("Acme Corp");
        c.setCompanyFullName("Acme Corporation");
        c.setBillingAddress("123 Le Loi");
        c.setAddresses("[{\"detail\":\"123 Le Loi\"}]");
        return c;
    }

    private static Job approvedBlindJob(Long id, User recruiter, int slaDays) {
        Job job = new Job();
        job.setId(id);
        job.setTitle("Backend Intern");
        job.setCompany("Acme Corp");
        job.setRecruiter(recruiter);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setDeletedAt(null);
        job.setSlaDays(slaDays);
        job.setBlindModeEnabled(true);
        job.setApplicationDeadline(LocalDate.now().plusDays(30));
        return job;
    }

    private static JobMicroTask jobMicroTask(Job job, int durationMinutes, String prompt, String fallbackQuestion) {
        JobMicroTask mt = new JobMicroTask();
        mt.setId(job.getId() * 10);
        mt.setJob(job);
        mt.setTitle("Java Coding Challenge");
        mt.setPrompt(prompt);
        mt.setTaskFormat(MicroTaskFormat.CODE_EDITOR);
        mt.setCodeLanguage("java");
        mt.setStarterCode("// write your code here\n");
        mt.setDurationMinutes(durationMinutes);
        mt.setFallbackDefenseQuestion(fallbackQuestion);
        mt.setEvaluationRubric("Clarity and correctness");
        return mt;
    }

    private static MicroTaskRequest validMicroTaskRequest(Integer durationMinutes, String prompt) {
        return new MicroTaskRequest(
                "Backend Mini Task",
                prompt,
                MicroTaskFormat.CODE_EDITOR,
                "java",
                "// starter",
                durationMinutes,
                "Explain your time complexity",
                "Correctness and readability"
        );
    }

    private static RecruiterJobRequest recruiterJobRequest(String title, boolean blindMode, MicroTaskRequest microTask) {
        return new RecruiterJobRequest(
                title,
                "Acme Corp",
                "Recruiter Manager",
                "123 Le Loi",
                "INTERN",
                "500",
                "USD",
                "ONSITE",
                "NO_EXPERIENCE",
                LocalDate.now().plusDays(20),
                "Build APIs",
                7,
                blindMode,
                microTask
        );
    }

    private static JobApplication blindApplication(
            Long id,
            Job job,
            User candidate,
            JobApplicationStatus status,
            String anonymousCode) {
        JobApplication app = new JobApplication();
        app.setId(id);
        app.setJob(job);
        app.setApplicant(candidate);
        app.setStatus(status);
        app.setBlind(true);
        app.setAnonymousCode(anonymousCode);
        app.setAppliedCvUrl(null);
        return app;
    }

    private static MicroTaskSubmission submission(
            Long id,
            JobApplication app,
            LocalDateTime startedAt,
            LocalDateTime deadlineAt,
            String content) {
        MicroTaskSubmission sub = new MicroTaskSubmission();
        sub.setId(id);
        sub.setApplication(app);
        sub.setStartedAt(startedAt);
        sub.setDeadlineAt(deadlineAt);
        sub.setContent(content);
        return sub;
    }

    private static final class MicroTaskFixture {
        final JobRepository jobRepository = mock(JobRepository.class);
        final JobMicroTaskRepository jobMicroTaskRepository = mock(JobMicroTaskRepository.class);
        final JobApplicationRepository applicationRepository = mock(JobApplicationRepository.class);
        final MicroTaskSubmissionRepository submissionRepository = mock(MicroTaskSubmissionRepository.class);
        final MicroTaskSnapshotRepository snapshotRepository = mock(MicroTaskSnapshotRepository.class);
        final UserRepository userRepository = mock(UserRepository.class);
        final JobService jobService = mock(JobService.class);
        final NotificationService notificationService = mock(NotificationService.class);
        final EmailService emailService = mock(EmailService.class);
        final AuthenticityAnalyzer authenticityAnalyzer = new AuthenticityAnalyzer();
        final DefenseQuestionGenerator defenseQuestionGenerator = new FallbackDefenseQuestionGenerator();

        final User recruiter;
        final User candidate;
        final Job job;
        final JobMicroTask microTask;
        final MicroTaskService service;

        MicroTaskFixture(LocalDateTime fixedNow) {
            this.recruiter = recruiter(20L, "hr@acme.com", true);
            this.candidate = sensitiveCandidate(77L);
            this.job = approvedBlindJob(100L, recruiter, 7);
            this.job.setApplicationDeadline(fixedNow.toLocalDate().plusDays(10));
            this.microTask = jobMicroTask(job, 20, "Solve the concurrency problem", "Why did you pick this lock?");

            when(jobRepository.findById(job.getId())).thenReturn(Optional.of(job));
            when(jobMicroTaskRepository.findByJobId(job.getId())).thenReturn(Optional.of(microTask));
            when(userRepository.findById(candidate.getId())).thenReturn(Optional.of(candidate));
            when(userRepository.findById(recruiter.getId())).thenReturn(Optional.of(recruiter));

            Clock fixedClock = Clock.fixed(fixedNow.atZone(ZONE).toInstant(), ZONE);
            this.service = new MicroTaskService(
                    jobRepository,
                    jobMicroTaskRepository,
                    applicationRepository,
                    submissionRepository,
                    snapshotRepository,
                    userRepository,
                    jobService,
                    notificationService,
                    emailService,
                    authenticityAnalyzer,
                    defenseQuestionGenerator,
                    fixedClock,
                    15L,
                    30L,
                    65L,
                    5L,
                    2L
            );
        }
    }
}
