package com.internhiring.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.MicroTaskDefenseRequest;
import com.internhiring.backend.dto.MicroTaskDefenseResponse;
import com.internhiring.backend.dto.MicroTaskSessionResponse;
import com.internhiring.backend.dto.MicroTaskSnapshotRequest;
import com.internhiring.backend.dto.MicroTaskSnapshotResponse;
import com.internhiring.backend.dto.MicroTaskSubmissionRecruiterResponse;
import com.internhiring.backend.dto.MicroTaskSubmitRequest;
import com.internhiring.backend.dto.MicroTaskSubmitResponse;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.MicroTaskSnapshotRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Slf4j
public class MicroTaskService {

    private static final int MAX_CONTENT_SNAPSHOT_CHARS = 20_000;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final JobRepository jobRepository;
    private final JobMicroTaskRepository jobMicroTaskRepository;
    private final JobApplicationRepository applicationRepository;
    private final MicroTaskSubmissionRepository submissionRepository;
    private final MicroTaskSnapshotRepository snapshotRepository;
    private final UserRepository userRepository;
    private final JobService jobService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final AuthenticityAnalyzer authenticityAnalyzer;
    private final DefenseQuestionGenerator defenseQuestionGenerator;
    private final Clock clock;

    @Value("${micro-task.snapshot-grace-seconds:15}")
    private long snapshotGraceSeconds = 15;

    @Value("${micro-task.submit-grace-seconds:30}")
    private long submitGraceSeconds = 30;

    @Value("${micro-task.defense-duration-seconds:65}")
    private long defenseDurationSeconds = 65;

    @Value("${micro-task.abandoned-in-progress-grace-minutes:5}")
    private long abandonedInProgressGraceMinutes = 5;

    @Value("${micro-task.abandoned-defense-grace-minutes:2}")
    private long abandonedDefenseGraceMinutes = 2;

    @Value("${app.test-mode:false}")
    private boolean testMode;

    @Autowired
    public MicroTaskService(
            JobRepository jobRepository,
            JobMicroTaskRepository jobMicroTaskRepository,
            JobApplicationRepository applicationRepository,
            MicroTaskSubmissionRepository submissionRepository,
            MicroTaskSnapshotRepository snapshotRepository,
            UserRepository userRepository,
            JobService jobService,
            NotificationService notificationService,
            EmailService emailService,
            AuthenticityAnalyzer authenticityAnalyzer,
            DefenseQuestionGenerator defenseQuestionGenerator) {
        this.jobRepository = jobRepository;
        this.jobMicroTaskRepository = jobMicroTaskRepository;
        this.applicationRepository = applicationRepository;
        this.submissionRepository = submissionRepository;
        this.snapshotRepository = snapshotRepository;
        this.userRepository = userRepository;
        this.jobService = jobService;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.authenticityAnalyzer = authenticityAnalyzer;
        this.defenseQuestionGenerator = defenseQuestionGenerator;
        this.clock = Clock.systemDefaultZone();
    }

    public MicroTaskService(
            JobRepository jobRepository,
            JobMicroTaskRepository jobMicroTaskRepository,
            JobApplicationRepository applicationRepository,
            MicroTaskSubmissionRepository submissionRepository,
            MicroTaskSnapshotRepository snapshotRepository,
            UserRepository userRepository,
            JobService jobService,
            NotificationService notificationService,
            EmailService emailService,
            AuthenticityAnalyzer authenticityAnalyzer,
            DefenseQuestionGenerator defenseQuestionGenerator,
            Clock clock,
            long snapshotGraceSeconds,
            long submitGraceSeconds,
            long defenseDurationSeconds,
            long abandonedInProgressGraceMinutes,
            long abandonedDefenseGraceMinutes) {
        this.jobRepository = jobRepository;
        this.jobMicroTaskRepository = jobMicroTaskRepository;
        this.applicationRepository = applicationRepository;
        this.submissionRepository = submissionRepository;
        this.snapshotRepository = snapshotRepository;
        this.userRepository = userRepository;
        this.jobService = jobService;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.authenticityAnalyzer = authenticityAnalyzer;
        this.defenseQuestionGenerator = defenseQuestionGenerator;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        this.snapshotGraceSeconds = snapshotGraceSeconds;
        this.submitGraceSeconds = submitGraceSeconds;
        this.defenseDurationSeconds = defenseDurationSeconds;
        this.abandonedInProgressGraceMinutes = abandonedInProgressGraceMinutes;
        this.abandonedDefenseGraceMinutes = abandonedDefenseGraceMinutes;
    }

    @Transactional
    public MicroTaskSessionResponse startSession(Long jobId, Long applicantId) {
        LocalDateTime now = LocalDateTime.now(clock);

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.job_not_found")));

        if (job.getDeletedAt() != null || job.isHidden() || job.getStatus() != JobStatus.APPROVED) {
            throw new IllegalArgumentException(Translator.toLocale("error.job_closed"));
        }

        if (job.getApplicationDeadline() != null && job.getApplicationDeadline().isBefore(LocalDate.now(clock))) {
            jobService.hideExpiredJobInNewTransaction(job.getId());
            throw new IllegalArgumentException(Translator.toLocale("error.job_expired"));
        }

        if (job.resolveEffectiveBlindScreeningMode() != BlindScreeningMode.MICRO_TASK) {
            throw new IllegalArgumentException(Translator.toLocale("error.job_not_blind_mode"));
        }

        JobMicroTask microTask = jobMicroTaskRepository.findByJobId(jobId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.micro_task_not_found")));

        User candidate = userRepository.findById(applicantId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.candidate_not_found")));

        Optional<JobApplication> existingOpt = applicationRepository.findByJobIdAndApplicantId(jobId, applicantId);
        if (existingOpt.isPresent()) {
            return resumeOrRejectExistingSession(existingOpt.get(), job, microTask, now);
        }

        JobApplication application = new JobApplication();
        application.setJob(job);
        application.setApplicant(candidate);
        application.setAppliedCvUrl(null);
        application.setStatus(JobApplicationStatus.IN_PROGRESS);
        application.setBlind(true);
        application.setAnonymousCode(generateAnonymousCode(jobId));
        application.setSlaDeadlineAt(null);
        application.setSlaReminderSent(false);

        try {
            JobApplication savedApp = applicationRepository.saveAndFlush(application);
            if (savedApp != null) {
                application = savedApp;
            }
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException(Translator.toLocale("error.already_applied"));
        }

        String starterContent = microTask.getStarterCode() != null ? microTask.getStarterCode() : "";
        LocalDateTime deadlineAt = now.plusMinutes(microTask.getDurationMinutes());

        MicroTaskSubmission submission = new MicroTaskSubmission();
        submission.setApplication(application);
        submission.setStartedAt(now);
        submission.setDeadlineAt(deadlineAt);
        submission.setContent(starterContent);
        MicroTaskSubmission savedSubmission = submissionRepository.save(submission);
        if (savedSubmission != null) {
            submission = savedSubmission;
        }

        long remainingSeconds = Math.max(0L, Duration.between(now, deadlineAt).getSeconds());
        return new MicroTaskSessionResponse(
                application.getId(),
                job.getId(),
                application.getAnonymousCode(),
                application.getStatus().name(),
                false,
                microTask.getTitle(),
                microTask.getPrompt(),
                microTask.getTaskFormat(),
                microTask.getCodeLanguage(),
                microTask.getStarterCode(),
                microTask.getDurationMinutes(),
                submission.getContent(),
                0,
                now,
                submission.getStartedAt(),
                submission.getDeadlineAt(),
                remainingSeconds,
                null,
                null,
                null
        );
    }

    @Transactional
    public MicroTaskSnapshotResponse saveSnapshot(Long jobId, Long applicantId, MicroTaskSnapshotRequest request) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (request == null || request.seqNo() == null || request.seqNo() < 1) {
            throw new IllegalArgumentException("Sequence number is required");
        }

        JobApplication application = applicationRepository.findByJobIdAndApplicantId(jobId, applicantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        if (application.getStatus() != JobApplicationStatus.IN_PROGRESS) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_not_in_progress"));
        }

        MicroTaskSubmission submission = submissionRepository.findByApplicationIdForUpdate(application.getId())
                .or(() -> submissionRepository.findByApplicationId(application.getId()))
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        JobMicroTask microTask = jobMicroTaskRepository.findByJobId(jobId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.micro_task_not_found")));

        if (now.isAfter(submission.getDeadlineAt().plusSeconds(snapshotGraceSeconds))) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_deadline_passed"));
        }

        long remainingSeconds = Math.max(0L, Duration.between(now, submission.getDeadlineAt()).getSeconds());
        int seqNo = request.seqNo();

        if (snapshotRepository.existsBySubmissionIdAndSeqNo(submission.getId(), seqNo)) {
            return new MicroTaskSnapshotResponse(
                    application.getId(),
                    seqNo,
                    true,
                    now,
                    remainingSeconds,
                    submission.getTotalPasteEvents(),
                    submission.getMaxPasteChars(),
                    submission.getTotalTabSwitches()
            );
        }

        int starterLen = microTask.getStarterCode() != null ? microTask.getStarterCode().length() : 0;
        int previousLength = snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(submission.getId())
                .map(MicroTaskSnapshot::getContentLength)
                .orElse(starterLen);

        String content = request.content() != null ? request.content() : "";
        int deltaChars = content.length() - previousLength;
        int pasteEventsDelta = nonNeg(request.pasteEventsDelta());
        int maxPasteCharsDelta = nonNeg(request.maxPasteCharsDelta());
        int tabSwitchesDelta = nonNeg(request.tabSwitchesDelta());

        boolean keepContentSnapshot = seqNo == 1
                || seqNo % 4 == 0
                || deltaChars > 150
                || pasteEventsDelta > 0
                || maxPasteCharsDelta > 100;

        MicroTaskSnapshot snapshot = new MicroTaskSnapshot();
        snapshot.setSubmission(submission);
        snapshot.setSeqNo(seqNo);
        snapshot.setCapturedAt(now);
        snapshot.setContentLength(content.length());
        snapshot.setDeltaChars(deltaChars);
        snapshot.setPasteEventsDelta(pasteEventsDelta);
        snapshot.setMaxPasteCharsDelta(maxPasteCharsDelta);
        snapshot.setTabSwitchesDelta(tabSwitchesDelta);
        snapshot.setContentSnapshot(keepContentSnapshot ? truncate(content, MAX_CONTENT_SNAPSHOT_CHARS) : null);
        try {
            snapshotRepository.save(snapshot);
            snapshotRepository.flush();
        } catch (DataIntegrityViolationException e) {
            return new MicroTaskSnapshotResponse(
                    application.getId(),
                    seqNo,
                    true,
                    now,
                    remainingSeconds,
                    submission.getTotalPasteEvents(),
                    submission.getMaxPasteChars(),
                    submission.getTotalTabSwitches()
            );
        }

        submission.setTotalPasteEvents(submission.getTotalPasteEvents() + pasteEventsDelta);
        submission.setMaxPasteChars(Math.max(submission.getMaxPasteChars(), maxPasteCharsDelta));
        submission.setTotalTabSwitches(submission.getTotalTabSwitches() + tabSwitchesDelta);
        submission.setContent(content);
        submissionRepository.save(submission);

        return new MicroTaskSnapshotResponse(
                application.getId(),
                seqNo,
                false,
                now,
                remainingSeconds,
                submission.getTotalPasteEvents(),
                submission.getMaxPasteChars(),
                submission.getTotalTabSwitches()
        );
    }

    @Transactional
    public MicroTaskSubmitResponse submitTask(Long jobId, Long applicantId, MicroTaskSubmitRequest request) {
        LocalDateTime now = LocalDateTime.now(clock);

        JobApplication application = applicationRepository.findByJobIdAndApplicantId(jobId, applicantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        if (application.getStatus() == JobApplicationStatus.AWAITING_DEFENSE) {
            MicroTaskSubmission submission = submissionRepository.findByApplicationId(application.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            Translator.toLocale("error.micro_task_submission_not_found")));
            long defenseRemaining = submission.getDefenseDeadlineAt() != null
                    ? Math.max(0L, Duration.between(now, submission.getDefenseDeadlineAt()).getSeconds())
                    : 0L;
            return new MicroTaskSubmitResponse(
                    application.getId(),
                    application.getAnonymousCode(),
                    application.getStatus().name(),
                    submission.getSubmittedAt(),
                    submission.getDefenseQuestion(),
                    submission.getDefenseSource(),
                    submission.getDefenseStartedAt(),
                    submission.getDefenseDeadlineAt(),
                    defenseRemaining
            );
        }

        if (application.getStatus() != JobApplicationStatus.IN_PROGRESS) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_not_in_progress"));
        }

        MicroTaskSubmission submission = submissionRepository.findByApplicationId(application.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        JobMicroTask microTask = jobMicroTaskRepository.findByJobId(jobId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.micro_task_not_found")));

        if (!testMode && now.isAfter(submission.getDeadlineAt().plusSeconds(submitGraceSeconds))) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_deadline_passed"));
        }

        String finalContent = (request != null && request.finalContent() != null)
                ? request.finalContent()
                : (submission.getContent() != null ? submission.getContent() : "");
        boolean bypassTelemetry = testMode && request != null && Boolean.TRUE.equals(request.ignoreTelemetryPenalties());

        Optional<MicroTaskSnapshot> lastSnapOpt = snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(submission.getId());
        int starterLen = microTask.getStarterCode() != null ? microTask.getStarterCode().length() : 0;
        int prevLen = lastSnapOpt.map(MicroTaskSnapshot::getContentLength).orElse(starterLen);
        int deltaChars = finalContent.length() - prevLen;
        int pasteDelta = bypassTelemetry ? 0 : nonNeg(request != null ? request.pasteEventsDelta() : null);
        int maxPasteDelta = bypassTelemetry ? 0 : nonNeg(request != null ? request.maxPasteCharsDelta() : null);
        int tabDelta = bypassTelemetry ? 0 : nonNeg(request != null ? request.tabSwitchesDelta() : null);

        if (bypassTelemetry) {
            submission.setTotalPasteEvents(0);
            submission.setMaxPasteChars(0);
            submission.setTotalTabSwitches(0);
        }

        MicroTaskSnapshot finalSnapshot = null;
        if (lastSnapOpt.isEmpty() || deltaChars != 0 || pasteDelta > 0 || maxPasteDelta > 0 || tabDelta > 0) {
            int nextSeqNo = lastSnapOpt.map(s -> s.getSeqNo() + 1).orElse(1);
            finalSnapshot = new MicroTaskSnapshot();
            finalSnapshot.setSubmission(submission);
            finalSnapshot.setSeqNo(nextSeqNo);
            finalSnapshot.setCapturedAt(now);
            finalSnapshot.setContentLength(finalContent.length());
            finalSnapshot.setDeltaChars(deltaChars);
            finalSnapshot.setPasteEventsDelta(pasteDelta);
            finalSnapshot.setMaxPasteCharsDelta(maxPasteDelta);
            finalSnapshot.setTabSwitchesDelta(tabDelta);
            finalSnapshot.setContentSnapshot(truncate(finalContent, MAX_CONTENT_SNAPSHOT_CHARS));
            snapshotRepository.save(finalSnapshot);

            submission.setTotalPasteEvents(submission.getTotalPasteEvents() + pasteDelta);
            submission.setMaxPasteChars(Math.max(submission.getMaxPasteChars(), maxPasteDelta));
            submission.setTotalTabSwitches(submission.getTotalTabSwitches() + tabDelta);
        }

        submission.setContent(finalContent);
        submission.setSubmittedAt(now);

        List<MicroTaskSnapshot> snapshots = new ArrayList<>(
                snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId()));
        if (finalSnapshot != null) {
            int syntheticSeqNo = finalSnapshot.getSeqNo();
            boolean present = snapshots.stream().anyMatch(s -> s != null && s.getSeqNo() == syntheticSeqNo);
            if (!present) {
                snapshots.add(finalSnapshot);
            }
        }

        if (bypassTelemetry) {
            submission.setAuthenticityLevel(com.internhiring.backend.entity.AuthenticityLevel.HIGH);
            submission.setAuthenticityFlags(serializeFlags(List.of()));
        } else {
            AuthenticityAnalyzer.AuthenticityResult analysis =
                    authenticityAnalyzer.analyze(microTask, submission, snapshots, false);
            submission.setAuthenticityLevel(analysis.level());
            submission.setAuthenticityFlags(serializeFlags(analysis.flags()));
        }

        DefenseQuestionGenerator.GeneratedDefenseQuestion generated =
                defenseQuestionGenerator.generate(microTask, submission);
        String defenseQuestion = (generated != null && generated.question() != null && !generated.question().isBlank())
                ? generated.question()
                : microTask.getFallbackDefenseQuestion();
        DefenseSource defenseSource = (generated != null && generated.source() != null)
                ? generated.source()
                : DefenseSource.RECRUITER_FALLBACK;

        long effectiveDefenseSeconds = testMode ? Math.max(defenseDurationSeconds, 1800L) : defenseDurationSeconds;
        LocalDateTime defenseDeadlineAt = now.plusSeconds(effectiveDefenseSeconds);
        submission.setDefenseQuestion(defenseQuestion);
        submission.setDefenseSource(defenseSource);
        submission.setDefenseStartedAt(now);
        submission.setDefenseDeadlineAt(defenseDeadlineAt);

        application.setStatus(JobApplicationStatus.AWAITING_DEFENSE);
        submissionRepository.save(submission);
        applicationRepository.save(application);

        long defenseRemainingSeconds = Math.max(0L, Duration.between(now, defenseDeadlineAt).getSeconds());
        return new MicroTaskSubmitResponse(
                application.getId(),
                application.getAnonymousCode(),
                application.getStatus().name(),
                submission.getSubmittedAt(),
                submission.getDefenseQuestion(),
                submission.getDefenseSource(),
                submission.getDefenseStartedAt(),
                submission.getDefenseDeadlineAt(),
                defenseRemainingSeconds
        );
    }

    @Transactional
    public MicroTaskDefenseResponse submitDefense(Long jobId, Long applicantId, MicroTaskDefenseRequest request) {
        LocalDateTime now = LocalDateTime.now(clock);

        JobApplication application = applicationRepository.findByJobIdAndApplicantId(jobId, applicantId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        if (application.getStatus() != JobApplicationStatus.AWAITING_DEFENSE) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_not_awaiting_defense"));
        }

        MicroTaskSubmission submission = submissionRepository.findByApplicationId(application.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        JobMicroTask microTask = jobMicroTaskRepository.findByJobId(jobId).orElse(null);

        String answer = trimToNull(request != null ? request.defenseAnswer() : null);
        boolean defenseMissed = (answer == null)
                || (!testMode && submission.getDefenseDeadlineAt() != null && now.isAfter(submission.getDefenseDeadlineAt()));

        submission.setDefenseAnswer(answer);
        submission.setDefenseSubmittedAt(now);

        List<MicroTaskSnapshot> snapshots = snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId());
        AuthenticityAnalyzer.AuthenticityResult analysis =
                authenticityAnalyzer.analyze(microTask, submission, snapshots, defenseMissed);
        submission.setAuthenticityLevel(analysis.level());
        submission.setAuthenticityFlags(serializeFlags(analysis.flags()));

        Job job = application.getJob();
        LocalDateTime slaDeadlineAt = now.plusDays(validSlaDays(job));
        application.setStatus(JobApplicationStatus.BLIND_REVIEW);
        application.setSlaDeadlineAt(slaDeadlineAt);
        application.setSlaReminderSent(false);

        submissionRepository.save(submission);
        applicationRepository.save(application);

        notifyCandidateSubmissionConfirmation(application.getApplicant(), job);
        notifyRecruiterNewBlindSubmission(job, application);

        return new MicroTaskDefenseResponse(
                application.getId(),
                application.getAnonymousCode(),
                application.getStatus().name(),
                submission.getDefenseSubmittedAt(),
                defenseMissed,
                application.getSlaDeadlineAt()
        );
    }

    @Transactional(readOnly = true)
    public MicroTaskSubmissionRecruiterResponse getSubmissionForRecruiter(
            Long jobId,
            Long applicationId,
            Long recruiterId) {
        jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(jobId, recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.job_not_found")));

        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.application_not_found")));

        if (application.getJob() == null || !application.getJob().getId().equals(jobId)) {
            throw new IllegalArgumentException(Translator.toLocale("error.application_mismatch"));
        }

        if (application.getStatus() == JobApplicationStatus.IN_PROGRESS
                || application.getStatus() == JobApplicationStatus.AWAITING_DEFENSE) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_submission_not_ready"));
        }

        MicroTaskSubmission submission = submissionRepository.findByApplicationId(application.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        Translator.toLocale("error.micro_task_submission_not_found")));

        JobMicroTask microTask = jobMicroTaskRepository.findByJobId(jobId).orElse(null);
        List<MicroTaskSnapshot> snapshots = snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId());

        // Zero-Leak Guard: reveal candidate PII and CV only when non-blind or explicitly unmasked.
        boolean unmasked = !application.isBlind() || application.getUnmaskedAt() != null;
        User applicant = application.getApplicant();

        Long applicantId = null;
        String applicantName = null;
        String applicantEmail = null;
        String applicantPhone = null;
        String applicantAvatarUrl = null;
        String appliedCvUrl = null;
        if (unmasked) {
            if (applicant != null) {
                applicantId = applicant.getId();
                applicantName = fullName(applicant);
                applicantEmail = applicant.getEmail();
                applicantPhone = applicant.getPhoneNumber();
                applicantAvatarUrl = applicant.getAvatarUrl();
            }
            appliedCvUrl = application.getAppliedCvUrl();
        }

        List<MicroTaskSubmissionRecruiterResponse.SnapshotTimelineItem> timeline = snapshots.stream()
                .map(snap -> new MicroTaskSubmissionRecruiterResponse.SnapshotTimelineItem(
                        snap.getSeqNo(),
                        snap.getCapturedAt(),
                        snap.getContentLength(),
                        snap.getDeltaChars(),
                        snap.getPasteEventsDelta(),
                        snap.getMaxPasteCharsDelta(),
                        snap.getTabSwitchesDelta(),
                        snap.getContentSnapshot()
                ))
                .toList();

        return new MicroTaskSubmissionRecruiterResponse(
                application.getId(),
                jobId,
                application.getAnonymousCode(),
                application.isBlind(),
                unmasked,
                application.getUnmaskedAt(),
                application.getStatus().name(),
                application.getSlaDeadlineAt(),
                applicantId,
                applicantName,
                applicantEmail,
                applicantPhone,
                applicantAvatarUrl,
                appliedCvUrl,
                microTask != null ? microTask.getTitle() : null,
                microTask != null ? microTask.getTaskFormat() : null,
                microTask != null ? microTask.getCodeLanguage() : null,
                microTask != null ? microTask.getDurationMinutes() : 0,
                microTask != null ? microTask.getEvaluationRubric() : null,
                submission.getStartedAt(),
                submission.getDeadlineAt(),
                submission.getSubmittedAt(),
                submission.getContent(),
                submission.getAuthenticityLevel(),
                parseFlags(submission.getAuthenticityFlags()),
                submission.getTotalPasteEvents(),
                submission.getMaxPasteChars(),
                submission.getTotalTabSwitches(),
                submission.getDefenseQuestion(),
                submission.getDefenseSource(),
                submission.getDefenseStartedAt(),
                submission.getDefenseDeadlineAt(),
                submission.getDefenseSubmittedAt(),
                submission.getDefenseAnswer(),
                timeline
        );
    }

    @Transactional
    public void resetCandidateJobApplicationForTest(Long jobId, Long applicantId) {
        if (!testMode) {
            throw new org.springframework.security.access.AccessDeniedException("Test mode is disabled");
        }
        Optional<JobApplication> existingOpt = applicationRepository.findByJobIdAndApplicantId(jobId, applicantId);
        if (existingOpt.isEmpty()) {
            return;
        }
        JobApplication application = existingOpt.get();
        submissionRepository.findByApplicationId(application.getId()).ifPresent(submission -> {
            List<MicroTaskSnapshot> snapshots = snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId());
            if (!snapshots.isEmpty()) {
                snapshotRepository.deleteAll(snapshots);
            }
            submissionRepository.delete(submission);
        });
        applicationRepository.delete(application);
    }

    @Transactional
    public void finalizeAbandonedSessions(LocalDateTime now) {
        LocalDateTime effectiveNow = now != null ? now : LocalDateTime.now(clock);

        LocalDateTime inProgressCutoff = effectiveNow.minusMinutes(abandonedInProgressGraceMinutes);
        List<MicroTaskSubmission> abandonedInProgress = submissionRepository.findAbandonedInProgressSubmissions(
                JobApplicationStatus.IN_PROGRESS,
                inProgressCutoff
        );
        if (!abandonedInProgress.isEmpty()) {
            log.info("Auto-finalizing {} abandoned IN_PROGRESS micro-task sessions", abandonedInProgress.size());
            for (MicroTaskSubmission submission : abandonedInProgress) {
                JobApplication application = submission.getApplication();
                Job job = application.getJob();
                JobMicroTask microTask = job != null && job.getId() != null
                        ? jobMicroTaskRepository.findByJobId(job.getId()).orElse(null)
                        : null;
                List<MicroTaskSnapshot> snapshots =
                        snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId());

                submission.setSubmittedAt(submission.getDeadlineAt());
                submission.setDefenseQuestion(microTask != null ? microTask.getFallbackDefenseQuestion() : null);
                submission.setDefenseSource(DefenseSource.RECRUITER_FALLBACK);

                AuthenticityAnalyzer.AuthenticityResult analysis =
                        authenticityAnalyzer.analyze(microTask, submission, snapshots, true);
                submission.setAuthenticityLevel(analysis.level());
                submission.setAuthenticityFlags(serializeFlags(analysis.flags()));

                application.setStatus(JobApplicationStatus.BLIND_REVIEW);
                application.setSlaDeadlineAt(effectiveNow.plusDays(validSlaDays(job)));
                application.setSlaReminderSent(false);

                submissionRepository.save(submission);
                applicationRepository.save(application);

                notifyRecruiterNewBlindSubmission(job, application);
                notifyCandidateAutoSubmitted(application, job);
            }
        }

        LocalDateTime defenseCutoff = effectiveNow.minusMinutes(abandonedDefenseGraceMinutes);
        List<MicroTaskSubmission> abandonedDefense = submissionRepository.findAbandonedAwaitingDefenseSubmissions(
                JobApplicationStatus.AWAITING_DEFENSE,
                defenseCutoff
        );
        if (!abandonedDefense.isEmpty()) {
            log.info("Auto-finalizing {} abandoned AWAITING_DEFENSE micro-task sessions", abandonedDefense.size());
            for (MicroTaskSubmission submission : abandonedDefense) {
                JobApplication application = submission.getApplication();
                Job job = application.getJob();
                JobMicroTask microTask = job != null && job.getId() != null
                        ? jobMicroTaskRepository.findByJobId(job.getId()).orElse(null)
                        : null;
                List<MicroTaskSnapshot> snapshots =
                        snapshotRepository.findBySubmissionIdOrderBySeqNoAsc(submission.getId());

                AuthenticityAnalyzer.AuthenticityResult analysis =
                        authenticityAnalyzer.analyze(microTask, submission, snapshots, true);
                submission.setAuthenticityLevel(analysis.level());
                submission.setAuthenticityFlags(serializeFlags(analysis.flags()));

                application.setStatus(JobApplicationStatus.BLIND_REVIEW);
                application.setSlaDeadlineAt(effectiveNow.plusDays(validSlaDays(job)));
                application.setSlaReminderSent(false);

                submissionRepository.save(submission);
                applicationRepository.save(application);

                notifyRecruiterNewBlindSubmission(job, application);
                notifyCandidateAutoSubmitted(application, job);
            }
        }
    }

    private MicroTaskSessionResponse resumeOrRejectExistingSession(
            JobApplication existing,
            Job job,
            JobMicroTask microTask,
            LocalDateTime now) {
        if (existing.getStatus() == JobApplicationStatus.IN_PROGRESS) {
            MicroTaskSubmission submission = submissionRepository.findByApplicationId(existing.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            Translator.toLocale("error.micro_task_submission_not_found")));
            if (now.isBefore(submission.getDeadlineAt())) {
                int lastSeqNo = snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(submission.getId())
                        .map(MicroTaskSnapshot::getSeqNo)
                        .orElse(0);
                long remainingSeconds = Math.max(0L, Duration.between(now, submission.getDeadlineAt()).getSeconds());
                return new MicroTaskSessionResponse(
                        existing.getId(),
                        job.getId(),
                        existing.getAnonymousCode(),
                        existing.getStatus().name(),
                        true,
                        microTask.getTitle(),
                        microTask.getPrompt(),
                        microTask.getTaskFormat(),
                        microTask.getCodeLanguage(),
                        microTask.getStarterCode(),
                        microTask.getDurationMinutes(),
                        submission.getContent(),
                        lastSeqNo,
                        now,
                        submission.getStartedAt(),
                        submission.getDeadlineAt(),
                        remainingSeconds,
                        null,
                        null,
                        null
                );
            }
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_deadline_passed"));
        }

        if (existing.getStatus() == JobApplicationStatus.AWAITING_DEFENSE) {
            MicroTaskSubmission submission = submissionRepository.findByApplicationId(existing.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            Translator.toLocale("error.micro_task_submission_not_found")));
            if (submission.getDefenseDeadlineAt() != null && now.isBefore(submission.getDefenseDeadlineAt())) {
                int lastSeqNo = snapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(submission.getId())
                        .map(MicroTaskSnapshot::getSeqNo)
                        .orElse(0);
                long defenseRemainingSeconds = Math.max(
                        0L, Duration.between(now, submission.getDefenseDeadlineAt()).getSeconds());
                return new MicroTaskSessionResponse(
                        existing.getId(),
                        job.getId(),
                        existing.getAnonymousCode(),
                        existing.getStatus().name(),
                        true,
                        microTask.getTitle(),
                        microTask.getPrompt(),
                        microTask.getTaskFormat(),
                        microTask.getCodeLanguage(),
                        microTask.getStarterCode(),
                        microTask.getDurationMinutes(),
                        submission.getContent(),
                        lastSeqNo,
                        now,
                        submission.getStartedAt(),
                        submission.getDeadlineAt(),
                        0L,
                        submission.getDefenseQuestion(),
                        submission.getDefenseDeadlineAt(),
                        defenseRemainingSeconds
                );
            }
            throw new IllegalArgumentException(Translator.toLocale("error.already_applied"));
        }

        throw new IllegalArgumentException(Translator.toLocale("error.already_applied"));
    }

    private void notifyCandidateSubmissionConfirmation(User candidate, Job job) {
        if (candidate == null || !candidate.isEmailNotificationsEnabled() || candidate.getEmail() == null) {
            return;
        }
        String jobTitle = job != null && job.getTitle() != null ? job.getTitle() : "";
        String company = job != null && job.getCompany() != null ? job.getCompany() : "";
        String subject = Translator.toLocale("email.subject.apply_confirm");
        String body = buildSubmissionConfirmationEmail(fullName(candidate), jobTitle, company);
        emailService.sendEmail(candidate.getEmail(), subject, body);
    }

    private void notifyRecruiterNewBlindSubmission(Job job, JobApplication application) {
        User recruiter = resolveRecruiter(job);
        if (recruiter == null) {
            return;
        }
        String anonymousCode = application.getAnonymousCode() != null ? application.getAnonymousCode() : "";
        String jobTitle = job != null && job.getTitle() != null ? job.getTitle() : "";

        // Zero-Leak: only anonymousCode and jobTitle are sent to the recruiter.
        notificationService.sendNotification(
                recruiter,
                application,
                Translator.toLocale("notification.new_blind_candidate.title"),
                Translator.toLocale("notification.new_blind_candidate.desc", new Object[]{anonymousCode, jobTitle}),
                "NEW_BLIND_APPLICATION",
                false
        );

        if (recruiter.isEmailNotificationsEnabled() && recruiter.getEmail() != null) {
            String subject = Translator.toLocale("email.subject.new_blind_candidate", new Object[]{jobTitle});
            String body = buildNewBlindSubmissionEmail(fullName(recruiter), anonymousCode, jobTitle);
            emailService.sendEmail(recruiter.getEmail(), subject, body);
        }
    }

    private void notifyCandidateAutoSubmitted(JobApplication application, Job job) {
        User applicant = application.getApplicant();
        if (applicant == null) {
            return;
        }
        String jobTitle = job != null && job.getTitle() != null ? job.getTitle() : "";
        notificationService.sendNotification(
                applicant,
                application,
                Translator.toLocale("notification.micro_task_auto_submitted.title"),
                Translator.toLocale("notification.micro_task_auto_submitted.desc", new Object[]{jobTitle}),
                "MICRO_TASK_AUTO_SUBMITTED",
                true
        );
    }

    private User resolveRecruiter(Job job) {
        if (job == null || job.getRecruiter() == null) {
            return null;
        }
        User attached = job.getRecruiter();
        if (attached.getId() != null && userRepository != null) {
            return userRepository.findById(attached.getId()).orElse(attached);
        }
        return attached;
    }

    private String generateAnonymousCode(Long jobId) {
        for (int attempt = 0; attempt < 20; attempt++) {
            int value = SECURE_RANDOM.nextInt(0x1_000_000);
            String code = String.format("CAND-%06X", value);
            if (!applicationRepository.existsByJobIdAndAnonymousCode(jobId, code)) {
                return code;
            }
        }
        throw new IllegalStateException("Unable to generate unique anonymous code");
    }

    private int validSlaDays(Job job) {
        if (job != null && job.getSlaDays() >= 3 && job.getSlaDays() <= 14) {
            return job.getSlaDays();
        }
        return 7;
    }

    private int nonNeg(Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }

    private String truncate(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) {
            return value;
        }
        return value.substring(0, maxChars);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String serializeFlags(List<String> flags) {
        try {
            return OBJECT_MAPPER.writeValueAsString(flags == null ? List.of() : flags);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize authenticity flags", e);
        }
    }

    private List<String> parseFlags(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = OBJECT_MAPPER.readValue(rawJson, STRING_LIST_TYPE);
            if (parsed == null) {
                return List.of();
            }
            return parsed.stream()
                    .filter(flag -> flag != null && !flag.isBlank())
                    .toList();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private String fullName(User user) {
        if (user == null) {
            return "";
        }
        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
        String last = user.getLastName() != null ? user.getLastName().trim() : "";
        String combined = (first + " " + last).trim();
        return combined.isEmpty() ? (user.getEmail() != null ? user.getEmail() : "") : combined;
    }

    private String buildSubmissionConfirmationEmail(String candidateName, String jobTitle, String company) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{escapeHtml(candidateName)}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.apply_confirm.body1", new Object[]{escapeHtml(jobTitle), escapeHtml(company)}) +
                "  </p>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.apply_confirm.body2") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    private String buildNewBlindSubmissionEmail(String recruiterName, String anonymousCode, String jobTitle) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{escapeHtml(recruiterName)}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_blind_candidate.body1", new Object[]{escapeHtml(anonymousCode), escapeHtml(jobTitle)}) +
                "  </p>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_blind_candidate.body2") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
