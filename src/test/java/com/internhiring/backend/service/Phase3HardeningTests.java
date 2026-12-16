package com.internhiring.backend.service;

import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.MicroTaskRequest;
import com.internhiring.backend.dto.MicroTaskSnapshotRequest;
import com.internhiring.backend.dto.MicroTaskSnapshotResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.MicroTaskFormat;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.MicroTaskSnapshotRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase3HardeningTests {

    @BeforeAll
    static void initTranslator() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setUseCodeAsDefaultMessage(true);
        new Translator(messageSource);
    }

    @BeforeEach
    void setLocale() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
    }

    @AfterEach
    void clearLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    // -------------------------------------------------------------------------
    // Hardening #1: Blind Mode Checked Before No-CV Check in JobApplicationService
    // -------------------------------------------------------------------------

    @Test
    void cvLessCandidateApplyingToBlindJobGetsBlindModeErrorWhileNormalJobGetsNoCvError() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        JobApplicationService service = new JobApplicationService(
                appRepo, userRepo, jobRepo, jobService, notificationService, emailService);

        Job blindJob = approvedJob(100L, true);
        Job normalJob = approvedJob(101L, false);

        User emptyCvCandidate = new User();
        emptyCvCandidate.setId(10L);
        emptyCvCandidate.setRole(Role.CANDIDATE);
        emptyCvCandidate.setCvList(List.of());

        User nullCvCandidate = new User();
        nullCvCandidate.setId(11L);
        nullCvCandidate.setRole(Role.CANDIDATE);
        nullCvCandidate.setCvList(null);

        when(appRepo.existsByJobIdAndApplicantId(any(), any())).thenReturn(false);
        when(userRepo.findById(10L)).thenReturn(Optional.of(emptyCvCandidate));
        when(userRepo.findById(11L)).thenReturn(Optional.of(nullCvCandidate));
        when(jobRepo.findById(100L)).thenReturn(Optional.of(blindJob));
        when(jobRepo.findById(101L)).thenReturn(Optional.of(normalJob));

        ApplyJobRequest req = new ApplyJobRequest();
        req.setCvId("cv-1");

        String expectedBlindMsg = Translator.toLocale("error.blind_job_requires_micro_task");
        String expectedNoCvMsg = Translator.toLocale("error.no_cv");

        // Blind job + empty cvList -> blind_job_requires_micro_task (NOT no_cv)
        assertThatThrownBy(() -> service.applyForJob(100L, 10L, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expectedBlindMsg);

        // Blind job + null cvList -> blind_job_requires_micro_task (NOT no_cv)
        assertThatThrownBy(() -> service.applyForJob(100L, 11L, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expectedBlindMsg);

        // Normal job + empty/null cvList -> still reports error.no_cv
        assertThatThrownBy(() -> service.applyForJob(101L, 10L, req))
                .isInstanceOf(RuntimeException.class)
                .hasMessage(expectedNoCvMsg);
        assertThatThrownBy(() -> service.applyForJob(101L, 11L, req))
                .isInstanceOf(RuntimeException.class)
                .hasMessage(expectedNoCvMsg);

        verify(appRepo, never()).saveAndFlush(any());
    }

    // -------------------------------------------------------------------------
    // Hardening #2: Blacklist Scan on fallbackDefenseQuestion, starterCode, evaluationRubric
    // -------------------------------------------------------------------------

    @Test
    void createJobRevokesTrustedAndForcesPendingWhenBlacklistAppearsInAnyMicroTaskField() {
        assertCreateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// clean starter", 20,
                "Bạn cần cọc tiền giữ chỗ trước khi phỏng vấn không?",
                "Clean rubric"));

        assertCreateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// starter comment: chương trình lừa đảo nhận thưởng", 20,
                "Explain your algorithm",
                "Clean rubric"));

        assertCreateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// clean starter", 20,
                "Explain your algorithm",
                "Tiêu chí tuyển dụng mô hình đa cấp hoa hồng cao"));
    }

    @Test
    void updateJobRevokesTrustedAndForcesPendingWhenBlacklistAppearsInAnyMicroTaskField() {
        assertUpdateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// clean starter", 20,
                "Hãy đóng cọc tiền trước khi nhận offer",
                "Clean rubric"));

        assertUpdateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// starter: hướng dẫn lừa đảo khách hàng", 20,
                "Explain your algorithm",
                "Clean rubric"));

        assertUpdateJobTripsBlacklist(new MicroTaskRequest(
                "Clean Title", "Clean Prompt", MicroTaskFormat.CODE_EDITOR, "java",
                "// clean starter", 20,
                "Explain your algorithm",
                "Rubric: mời gọi mạng lưới đa cấp"));
    }

    private void assertCreateJobTripsBlacklist(MicroTaskRequest poisonedTask) {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        RecruiterJobService service = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService, microTaskRepo);

        User trustedRec = trustedRecruiter(30L);
        Company company = companyFor(trustedRec);

        when(companyRepo.findByRecruiterId(30L)).thenReturn(Optional.of(company));
        when(userRepo.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR))).thenReturn(List.of());
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> {
            Job j = inv.getArgument(0);
            j.setId(500L);
            return j;
        });
        when(microTaskRepo.save(any(JobMicroTask.class))).thenAnswer(inv -> inv.getArgument(0));

        RecruiterJobResponse resp = service.createJob(trustedRec, jobRequest(poisonedTask));

        assertThat(trustedRec.isTrusted()).isFalse();
        assertThat(resp.status()).isEqualTo(JobStatus.PENDING.name());
        verify(userRepo).save(trustedRec);
    }

    private void assertUpdateJobTripsBlacklist(MicroTaskRequest poisonedTask) {
        JobRepository jobRepo = mock(JobRepository.class);
        JobChangeLogRepository changeLogRepo = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepo = mock(UserRepository.class);
        SlaMetricsService slaMetricsService = mock(SlaMetricsService.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);

        RecruiterJobService service = new RecruiterJobService(
                jobRepo, changeLogRepo, companyRepo, notificationService, userRepo, slaMetricsService, microTaskRepo);

        User trustedRec = trustedRecruiter(31L);
        Company company = companyFor(trustedRec);

        Job existingJob = approvedJob(501L, true);
        existingJob.setRecruiter(trustedRec);
        existingJob.setTitle("Clean Backend Intern");
        existingJob.setLocation("123 Le Loi");
        existingJob.setType("INTERN");
        existingJob.setDescription("Clean job description");

        JobMicroTask existingTask = new JobMicroTask();
        existingTask.setId(601L);
        existingTask.setJob(existingJob);
        existingTask.setTitle("Clean Title");
        existingTask.setPrompt("Clean Prompt");
        existingTask.setTaskFormat(MicroTaskFormat.CODE_EDITOR);
        existingTask.setCodeLanguage("java");
        existingTask.setStarterCode("// clean starter");
        existingTask.setDurationMinutes(20);
        existingTask.setFallbackDefenseQuestion("Explain your algorithm");
        existingTask.setEvaluationRubric("Clean rubric");

        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(501L, 31L)).thenReturn(Optional.of(existingJob));
        when(companyRepo.findByRecruiterId(31L)).thenReturn(Optional.of(company));
        when(microTaskRepo.findByJobId(501L)).thenReturn(Optional.of(existingTask));
        when(microTaskRepo.save(any(JobMicroTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR))).thenReturn(List.of());

        RecruiterJobResponse resp = service.updateJob(trustedRec, 501L, jobRequest(poisonedTask));

        assertThat(trustedRec.isTrusted()).isFalse();
        assertThat(resp.status()).isEqualTo(JobStatus.PENDING.name());
        verify(userRepo).save(trustedRec);
    }

    // -------------------------------------------------------------------------
    // Hardening #3: Concurrent Duplicate seqNo in MicroTaskService.saveSnapshot
    // -------------------------------------------------------------------------

    @Test
    void saveSnapshotReturnsDuplicateIgnoredWithoutDoubleCountingWhenSaveOrFlushThrowsDataIntegrityViolation() {
        assertSnapshotRaceHandledGracefully(false);
        assertSnapshotRaceHandledGracefully(true);
    }

    private void assertSnapshotRaceHandledGracefully(boolean failOnFlushInsteadOfSave) {
        LocalDateTime now = LocalDateTime.of(2026, 9, 20, 10, 5, 0);
        Clock fixedClock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

        JobRepository jobRepo = mock(JobRepository.class);
        JobMicroTaskRepository microTaskRepo = mock(JobMicroTaskRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        MicroTaskSubmissionRepository subRepo = mock(MicroTaskSubmissionRepository.class);
        MicroTaskSnapshotRepository snapRepo = mock(MicroTaskSnapshotRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        MicroTaskService service = new MicroTaskService(
                jobRepo, microTaskRepo, appRepo, subRepo, snapRepo, userRepo,
                jobService, notificationService, emailService,
                new AuthenticityAnalyzer(), new FallbackDefenseQuestionGenerator(), fixedClock,
                15L, 30L, 65L, 5L, 2L);

        Job job = approvedJob(700L, true);
        JobMicroTask microTask = new JobMicroTask();
        microTask.setId(701L);
        microTask.setJob(job);
        microTask.setStarterCode("// start");
        microTask.setDurationMinutes(20);

        JobApplication app = new JobApplication();
        app.setId(800L);
        app.setJob(job);
        app.setStatus(JobApplicationStatus.IN_PROGRESS);
        app.setBlind(true);

        MicroTaskSubmission sub = new MicroTaskSubmission();
        sub.setId(900L);
        sub.setApplication(app);
        sub.setStartedAt(now.minusMinutes(5));
        sub.setDeadlineAt(now.plusMinutes(15));
        sub.setContent("existing draft");
        sub.setTotalPasteEvents(2);
        sub.setMaxPasteChars(40);
        sub.setTotalTabSwitches(3);

        when(appRepo.findByJobIdAndApplicantId(700L, 55L)).thenReturn(Optional.of(app));
        when(subRepo.findByApplicationIdForUpdate(800L)).thenReturn(Optional.of(sub));
        when(microTaskRepo.findByJobId(700L)).thenReturn(Optional.of(microTask));
        when(snapRepo.existsBySubmissionIdAndSeqNo(900L, 4)).thenReturn(false);
        when(snapRepo.findTopBySubmissionIdOrderBySeqNoDesc(900L)).thenReturn(Optional.empty());

        if (failOnFlushInsteadOfSave) {
            doThrow(new DataIntegrityViolationException("uq_micro_task_snapshots_submission_seq"))
                    .when(snapRepo).flush();
        } else {
            when(snapRepo.save(any(MicroTaskSnapshot.class)))
                    .thenThrow(new DataIntegrityViolationException("uq_micro_task_snapshots_submission_seq"));
        }

        MicroTaskSnapshotResponse response = service.saveSnapshot(
                700L, 55L, new MicroTaskSnapshotRequest(4, "concurrent duplicate content", 5, 200, 7));

        assertThat(response.duplicateIgnored()).isTrue();
        assertThat(response.seqNo()).isEqualTo(4);
        assertThat(response.totalPasteEvents()).isEqualTo(2);
        assertThat(response.maxPasteChars()).isEqualTo(40);
        assertThat(response.totalTabSwitches()).isEqualTo(3);

        assertThat(sub.getTotalPasteEvents()).isEqualTo(2);
        assertThat(sub.getMaxPasteChars()).isEqualTo(40);
        assertThat(sub.getTotalTabSwitches()).isEqualTo(3);
        assertThat(sub.getContent()).isEqualTo("existing draft");

        verify(subRepo).findByApplicationIdForUpdate(800L);
        verify(subRepo, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static Job approvedJob(Long id, boolean blindMode) {
        Job job = new Job();
        job.setId(id);
        job.setTitle("Backend Intern");
        job.setCompany("Acme Corp");
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setDeletedAt(null);
        job.setSlaDays(7);
        job.setBlindModeEnabled(blindMode);
        job.setApplicationDeadline(LocalDate.now().plusDays(20));
        return job;
    }

    private static User trustedRecruiter(Long id) {
        User u = new User();
        u.setId(id);
        u.setEmail("trusted" + id + "@acme.com");
        u.setFirstName("Trusted");
        u.setLastName("HR");
        u.setRole(Role.RECRUITER);
        u.setTrusted(true);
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

    private static RecruiterJobRequest jobRequest(MicroTaskRequest microTask) {
        return new RecruiterJobRequest(
                "Clean Backend Intern",
                "Acme Corp",
                "Trusted HR",
                "123 Le Loi",
                "INTERN",
                "500",
                "USD",
                "ONSITE",
                "NO_EXPERIENCE",
                LocalDate.now().plusDays(20),
                "Clean job description",
                7,
                true,
                microTask
        );
    }
}
