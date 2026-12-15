package com.internhiring.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.JobChangeLogResponse;
import com.internhiring.backend.dto.MicroTaskRequest;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobChangeLog;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;
import com.internhiring.backend.util.Translator;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class RecruiterJobService {

    private final JobRepository jobRepository;
    private final JobChangeLogRepository jobChangeLogRepository;
    private final CompanyRepository companyRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final SlaMetricsService slaMetricsService;
    private final JobMicroTaskRepository jobMicroTaskRepository;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    public RecruiterJobService(
            JobRepository jobRepository,
            JobChangeLogRepository jobChangeLogRepository,
            CompanyRepository companyRepository,
            NotificationService notificationService,
            UserRepository userRepository,
            SlaMetricsService slaMetricsService,
            JobMicroTaskRepository jobMicroTaskRepository) {
        this.jobRepository = jobRepository;
        this.jobChangeLogRepository = jobChangeLogRepository;
        this.companyRepository = companyRepository;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
        this.slaMetricsService = slaMetricsService;
        this.jobMicroTaskRepository = jobMicroTaskRepository;
    }

    public RecruiterJobService(
            JobRepository jobRepository,
            JobChangeLogRepository jobChangeLogRepository,
            CompanyRepository companyRepository,
            NotificationService notificationService,
            UserRepository userRepository,
            SlaMetricsService slaMetricsService) {
        this(jobRepository, jobChangeLogRepository, companyRepository, notificationService,
                userRepository, slaMetricsService, null);
    }

    public RecruiterJobService(
            JobRepository jobRepository,
            JobChangeLogRepository jobChangeLogRepository,
            CompanyRepository companyRepository,
            NotificationService notificationService,
            UserRepository userRepository) {
        this(jobRepository, jobChangeLogRepository, companyRepository, notificationService,
                userRepository, null, null);
    }

    public static final int FREE_ACTIVE_VISIBLE_JOB_LIMIT = 3;

    @Transactional(readOnly = true)
    public Page<RecruiterJobResponse> listJobs(User recruiter, boolean includeTrash, Pageable pageable) {
        Page<Job> jobs = includeTrash
                ? jobRepository.findByRecruiterIdOrderByCreatedAtDesc(recruiter.getId(), pageable)
                : jobRepository.findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(recruiter.getId(), pageable);
        Map<Long, JobMicroTask> microTasksByJobId = loadMicroTasksByJobId(jobs.getContent());
        return jobs.map(job -> RecruiterJobResponse.from(job, microTasksByJobId.get(job.getId())));
    }

    @Transactional
    public RecruiterJobResponse createJob(User recruiter, RecruiterJobRequest request) {
        if (request.applicationDeadline() != null && request.applicationDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Application deadline cannot be in the past");
        }

        Company company = findApprovedCompany(recruiter);
        if (slaMetricsService != null) {
            slaMetricsService.assertPostingNotBlocked(recruiter.getId(), company);
        }
        assertActiveVisibleJobQuota(recruiter);

        Job job = new Job();
        job.setRecruiter(recruiter);
        applyRequest(job, recruiter, company, request);

        MicroTaskRequest microTaskRequest = request.microTask();
        if (microTaskRequest != null) {
            validateMicroTaskRequest(microTaskRequest);
        }
        if (job.resolveEffectiveBlindScreeningMode() == BlindScreeningMode.MICRO_TASK
                && jobMicroTaskRepository != null
                && microTaskRequest == null) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_required"));
        }

        job.setStatus(moderationStatus(recruiter, job, microTaskRequest));

        job.setHidden(false);
        job.setDeletedAt(null);

        Job savedJob = jobRepository.save(job);
        JobMicroTask savedMicroTask = null;
        if (jobMicroTaskRepository != null && microTaskRequest != null) {
            JobMicroTask microTask = new JobMicroTask();
            microTask.setJob(savedJob);
            applyMicroTaskRequest(microTask, microTaskRequest);
            JobMicroTask persisted = jobMicroTaskRepository.save(microTask);
            savedMicroTask = persisted != null ? persisted : microTask;
        }
        notifyJobCreated(recruiter, savedJob);
        return RecruiterJobResponse.from(savedJob, savedMicroTask);
    }

    private void notifyJobCreated(User recruiter, Job job) {
        if (JobStatus.APPROVED.equals(job.getStatus())) {
            notificationService.sendJobNotification(
                    recruiter,
                    job,
                    Translator.toLocale("notification.job_approved.title"),
                    Translator.toLocale("notification.job_approved.desc", new Object[]{job.getTitle()}),
                    "JOB_APPROVED"
            );
            return;
        }

        notificationService.sendJobNotification(
                recruiter,
                job,
                Translator.toLocale("notification.job_pending.title"),
                Translator.toLocale("notification.job_pending.desc", new Object[]{job.getTitle()}),
                "JOB_PENDING_REVIEW"
        );

        userRepository.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR)).forEach(reviewer ->
                notificationService.sendJobNotification(
                        reviewer,
                        job,
                        Translator.toLocale("notification.job_wait_approve.title"),
                        Translator.toLocale("notification.job_wait_approve.desc", new Object[]{recruiter.getEmail(), job.getTitle()}),
                        "JOB_REVIEW_REQUEST"
                )
        );
    }

    //Xử lý blacklist từ khóa trong title, description
    private static final Pattern BLACKLIST_PATTERN = Pattern.compile(
        "(?i)(cá độ|đa cấp|cọc tiền|nạp tiền|tài xỉu|cờ bạc|lừa đảo|tín dụng đen)"
    );

    private boolean containsBlacklistedKeywords(String text) {
        if (text == null || text.isBlank()) return false;
        return BLACKLIST_PATTERN.matcher(text).find();
    }

    /** Trusted recruiters publish directly unless the content trips the blacklist; violating blacklist revokes trust. */
    private JobStatus moderationStatus(User recruiter, Job job, MicroTaskRequest microTaskRequest) {
        return moderationStatus(
                recruiter,
                job,
                microTaskRequest != null ? microTaskRequest.title() : null,
                microTaskRequest != null ? microTaskRequest.prompt() : null,
                microTaskRequest != null ? microTaskRequest.fallbackDefenseQuestion() : null,
                microTaskRequest != null ? microTaskRequest.starterCode() : null,
                microTaskRequest != null ? microTaskRequest.evaluationRubric() : null);
    }

    private JobStatus moderationStatus(User recruiter, Job job, JobMicroTask microTask) {
        return moderationStatus(
                recruiter,
                job,
                microTask != null ? microTask.getTitle() : null,
                microTask != null ? microTask.getPrompt() : null,
                microTask != null ? microTask.getFallbackDefenseQuestion() : null,
                microTask != null ? microTask.getStarterCode() : null,
                microTask != null ? microTask.getEvaluationRubric() : null);
    }

    private JobStatus moderationStatus(
            User recruiter,
            Job job,
            String microTaskTitle,
            String microTaskPrompt,
            String microTaskFallbackDefenseQuestion,
            String microTaskStarterCode,
            String microTaskEvaluationRubric) {
        boolean hasBlacklistedKeywords = containsBlacklistedKeywords(job.getTitle())
                || containsBlacklistedKeywords(job.getDescription())
                || containsBlacklistedKeywords(job.getEvaluationFocusTags())
                || containsBlacklistedKeywords(microTaskTitle)
                || containsBlacklistedKeywords(microTaskPrompt)
                || containsBlacklistedKeywords(microTaskFallbackDefenseQuestion)
                || containsBlacklistedKeywords(microTaskStarterCode)
                || containsBlacklistedKeywords(microTaskEvaluationRubric);
        if (hasBlacklistedKeywords && recruiter.isTrusted()) {
            recruiter.setTrusted(false);
            userRepository.save(recruiter);
        }
        return recruiter.isTrusted() && !hasBlacklistedKeywords ? JobStatus.APPROVED : JobStatus.PENDING;
    }

    @Transactional
    public RecruiterJobResponse updateHidden(User recruiter, Long id, boolean hidden) {
        Job job = findOwnJob(recruiter, id);
        if (!hidden && job.isHiddenByModerator()) {
            throw new AccessDeniedException("Job was hidden by a moderator and cannot be unhidden");
        }
        if (!hidden && job.isHidden()) {
            assertActiveVisibleJobQuota(recruiter);
        }
        job.setHidden(hidden);
        Job savedJob = jobRepository.save(job);
        return RecruiterJobResponse.from(savedJob, findMicroTask(savedJob.getId()));
    }

    @Transactional
    public RecruiterJobResponse updateJob(User recruiter, Long id, RecruiterJobRequest request) {
        Job job = findOwnJob(recruiter, id);
        LocalDate previousDeadline = job.getApplicationDeadline();
        JobMicroTask existingMicroTask = findMicroTask(job.getId());
        Map<String, Object> previousData = snapshotJob(job, existingMicroTask);

        applyRequest(job, recruiter, request);
        job.setDeletedAt(null);

        MicroTaskRequest microTaskRequest = request.microTask();
        if (microTaskRequest != null) {
            validateMicroTaskRequest(microTaskRequest);
        }
        if (job.resolveEffectiveBlindScreeningMode() == BlindScreeningMode.MICRO_TASK
                && jobMicroTaskRepository != null
                && microTaskRequest == null
                && existingMicroTask == null) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_required"));
        }

        JobMicroTask updatedMicroTask = existingMicroTask;
        if (jobMicroTaskRepository != null && microTaskRequest != null) {
            JobMicroTask targetMicroTask = existingMicroTask != null ? existingMicroTask : new JobMicroTask();
            targetMicroTask.setJob(job);
            applyMicroTaskRequest(targetMicroTask, microTaskRequest);
            JobMicroTask persisted = jobMicroTaskRepository.save(targetMicroTask);
            updatedMicroTask = persisted != null ? persisted : targetMicroTask;
        }

        // Extending an expired deadline unhides the job unless a moderator explicitly hid it.
        boolean wasExpired = previousDeadline != null && previousDeadline.isBefore(LocalDate.now());
        boolean nowOpen = job.getApplicationDeadline() == null || !job.getApplicationDeadline().isBefore(LocalDate.now());
        if (wasExpired && nowOpen && job.isHidden() && !job.isHiddenByModerator()) {
            job.setHidden(false);
        }

        Map<String, Object> newData = snapshotJob(job, updatedMicroTask);
        List<String> changedFields = changedFields(previousData, newData);
        if (!changedFields.isEmpty()) {
            saveChangeLog(job, recruiter, previousData, newData, changedFields);
            // Edited content is re-moderated so an approved job cannot be swapped for unreviewed content.
            JobStatus previousStatus = job.getStatus();
            job.setStatus(updatedMicroTask != null
                    ? moderationStatus(recruiter, job, updatedMicroTask)
                    : moderationStatus(recruiter, job, microTaskRequest));
            if (previousStatus != job.getStatus() && job.getStatus() == JobStatus.PENDING) {
                notifyJobCreated(recruiter, job);
            }
        }

        return RecruiterJobResponse.from(jobRepository.save(job), updatedMicroTask);
    }

    @Transactional(readOnly = true)
    public List<JobChangeLogResponse> listChangeLogs(User recruiter, Long id) {
        findOwnJob(recruiter, id);
        return jobChangeLogRepository.findByJobIdAndJobRecruiterIdOrderByCreatedAtDesc(id, recruiter.getId())
                .stream()
                .map(JobChangeLogResponse::from)
                .toList();
    }

    @Transactional
    public void trashJob(User recruiter, Long id) {
        Job job = findOwnJob(recruiter, id);
        job.setDeletedAt(LocalDateTime.now());
        jobRepository.save(job);
    }

    @Transactional
    public RecruiterJobResponse restoreJob(User recruiter, Long id) {
        Job job = jobRepository.findByIdAndRecruiterId(id, recruiter.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        if (job.getDeletedAt() != null && !job.isHidden()) {
            assertActiveVisibleJobQuota(recruiter);
        }
        job.setDeletedAt(null);
        Job savedJob = jobRepository.save(job);
        return RecruiterJobResponse.from(savedJob, findMicroTask(savedJob.getId()));
    }

    private void assertActiveVisibleJobQuota(User recruiter) {
        if (recruiter == null || recruiter.hasActiveMembership()) {
            return;
        }
        long activeVisible = jobRepository.countByRecruiterIdAndHiddenFalseAndDeletedAtIsNull(recruiter.getId());
        if (activeVisible >= FREE_ACTIVE_VISIBLE_JOB_LIMIT) {
            throw new IllegalArgumentException(Translator.toLocale("error.recruiter_job_quota_exceeded"));
        }
    }

    private Job findOwnJob(User recruiter, Long id) {
        return jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(id, recruiter.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
    }

    private void saveChangeLog(Job job, User actor, Map<String, Object> previousData, Map<String, Object> newData, List<String> changedFields) {
        JobChangeLog log = new JobChangeLog();
        log.setJob(job);
        log.setActor(actor);
        log.setPreviousData(writeJson(previousData));
        log.setNewData(writeJson(newData));
        log.setChangedFields(writeJson(changedFields));
        jobChangeLogRepository.save(log);
    }

    private Map<String, Object> snapshotJob(Job job, JobMicroTask microTask) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("title", valueOrEmpty(job.getTitle()));
        snapshot.put("location", valueOrEmpty(job.getLocation()));
        snapshot.put("type", valueOrEmpty(job.getType()));
        snapshot.put("salary", valueOrEmpty(job.getSalary()));
        snapshot.put("currency", valueOrEmpty(job.getCurrency()));
        snapshot.put("mode", valueOrEmpty(job.getMode()));
        snapshot.put("experience", valueOrEmpty(job.getExperience()));
        snapshot.put("applicationDeadline", job.getApplicationDeadline() == null ? "" : job.getApplicationDeadline().toString());
        snapshot.put("description", valueOrEmpty(job.getDescription()));
        snapshot.put("slaDays", job.getSlaDays());
        snapshot.put("blindModeEnabled", job.isBlindModeEnabled());
        snapshot.put("blindScreeningMode", job.resolveEffectiveBlindScreeningMode().name());
        snapshot.put("evaluationFocusTags", valueOrEmpty(job.getEvaluationFocusTags()));
        snapshot.put("microTaskTitle", microTask == null ? "" : valueOrEmpty(microTask.getTitle()));
        snapshot.put("microTaskPrompt", microTask == null ? "" : valueOrEmpty(microTask.getPrompt()));
        snapshot.put("microTaskFormat", microTask == null || microTask.getTaskFormat() == null ? "" : microTask.getTaskFormat().name());
        snapshot.put("microTaskCodeLanguage", microTask == null ? "" : valueOrEmpty(microTask.getCodeLanguage()));
        snapshot.put("microTaskStarterCode", microTask == null ? "" : valueOrEmpty(microTask.getStarterCode()));
        snapshot.put("microTaskDurationMinutes", microTask == null ? 0 : microTask.getDurationMinutes());
        snapshot.put("microTaskFallbackDefenseQuestion", microTask == null ? "" : valueOrEmpty(microTask.getFallbackDefenseQuestion()));
        snapshot.put("microTaskEvaluationRubric", microTask == null ? "" : valueOrEmpty(microTask.getEvaluationRubric()));
        return snapshot;
    }

    private JobMicroTask findMicroTask(Long jobId) {
        if (jobMicroTaskRepository == null || jobId == null) {
            return null;
        }
        return jobMicroTaskRepository.findByJobId(jobId).orElse(null);
    }

    private Map<Long, JobMicroTask> loadMicroTasksByJobId(List<Job> jobs) {
        if (jobMicroTaskRepository == null || jobs == null || jobs.isEmpty()) {
            return Map.of();
        }
        List<Long> jobIds = jobs.stream()
                .map(Job::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (jobIds.isEmpty()) {
            return Map.of();
        }
        return jobMicroTaskRepository.findByJobIdIn(jobIds).stream()
                .filter(task -> task.getJob() != null && task.getJob().getId() != null)
                .collect(Collectors.toMap(
                        task -> task.getJob().getId(),
                        task -> task,
                        (existing, replacement) -> existing
                ));
    }

    private void validateMicroTaskRequest(MicroTaskRequest request) {
        if (request.title() == null || request.title().isBlank()
                || request.prompt() == null || request.prompt().isBlank()
                || request.taskFormat() == null
                || request.fallbackDefenseQuestion() == null || request.fallbackDefenseQuestion().isBlank()) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_required"));
        }
        int duration = request.durationMinutes() != null ? request.durationMinutes() : 20;
        if (duration < 10 || duration > 45) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_invalid_duration"));
        }
    }

    private void applyMicroTaskRequest(JobMicroTask entity, MicroTaskRequest request) {
        entity.setTitle(request.title().trim());
        entity.setPrompt(request.prompt().trim());
        entity.setTaskFormat(request.taskFormat());
        entity.setCodeLanguage(trimToNull(request.codeLanguage()));
        entity.setStarterCode(request.starterCode());
        entity.setDurationMinutes(request.durationMinutes() != null ? request.durationMinutes() : 20);
        entity.setFallbackDefenseQuestion(request.fallbackDefenseQuestion().trim());
        entity.setEvaluationRubric(trimToNull(request.evaluationRubric()));
    }

    private List<String> changedFields(Map<String, Object> previousData, Map<String, Object> newData) {
        return newData.keySet().stream()
                .filter(field -> !Objects.equals(previousData.get(field), newData.get(field)))
                .toList();
    }

    private String writeJson(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to serialize job change log", exception);
        }
    }

    private String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    private Company findApprovedCompany(User recruiter) {
        return companyRepository.findByRecruiterId(recruiter.getId())
                .orElseThrow(() -> new IllegalStateException(
                        Translator.toLocale("error.company_profile_required_before_posting")));
    }

    private void applyRequest(Job job, User recruiter, RecruiterJobRequest request) {
        if (request.applicationDeadline() != null && request.applicationDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Application deadline cannot be in the past");
        }
        Company company = findApprovedCompany(recruiter);
        applyRequest(job, recruiter, company, request);
    }

    private void applyRequest(Job job, User recruiter, Company company, RecruiterJobRequest request) {
        if (request.applicationDeadline() != null && request.applicationDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Application deadline cannot be in the past");
        }

        if (request.slaDays() != null) {
            int slaDays = request.slaDays();
            if (slaDays < 3 || slaDays > 14) {
                throw new IllegalArgumentException(Translator.toLocale("error.invalid_sla_days"));
            }
            job.setSlaDays(slaDays);
        } else if (job.getSlaDays() < 3 || job.getSlaDays() > 14) {
            job.setSlaDays(7);
        }

        if (request.blindScreeningMode() != null) {
            BlindScreeningMode mode = request.blindScreeningMode();
            if (mode == BlindScreeningMode.STANDARD_CV) {
                throw new IllegalArgumentException(Translator.toLocale("error.blind_mode_mandatory"));
            }
            job.setBlindScreeningMode(mode);
            job.setBlindModeEnabled(true);
        } else if (request.blindModeEnabled() != null) {
            if (Boolean.TRUE.equals(request.blindModeEnabled())) {
                job.setBlindModeEnabled(true);
                if (job.getBlindScreeningMode() == null || job.getBlindScreeningMode() == BlindScreeningMode.STANDARD_CV) {
                    job.setBlindScreeningMode(BlindScreeningMode.MICRO_TASK);
                }
            } else {
                job.setBlindModeEnabled(false);
                job.setBlindScreeningMode(BlindScreeningMode.STANDARD_CV);
            }
        }

        if (request.evaluationFocusTags() != null) {
            List<String> normalizedTags = request.evaluationFocusTags().stream()
                    .filter(tag -> tag != null && !tag.isBlank())
                    .map(tag -> tag.trim().length() > 60 ? tag.trim().substring(0, 60) : tag.trim())
                    .distinct()
                    .limit(8)
                    .toList();
            job.setEvaluationFocusTags(normalizedTags.isEmpty() ? null : writeJson(normalizedTags));
        }

        job.setTitle(request.title().trim());
        job.setCompany(firstPresent(company.getCompanyDisplayName(), company.getCompanyFullName()));
        job.setEmployerName(firstPresent(fullName(recruiter), recruiter.getEmail()));
        job.setEmployerEmail(recruiter.getEmail());
        job.setLocation(resolveRegisteredLocation(company, request.location()));
        job.setType(trimToNull(request.type()));
        job.setSalary(trimToNull(request.salary()));
        job.setCurrency(trimToNull(request.currency()));
        job.setMode(trimToNull(request.mode()));
        job.setExperience(trimToNull(request.experience()));
        job.setApplicationDeadline(request.applicationDeadline());
        job.setDescription(trimToNull(request.description()));
    }

    private String resolveRegisteredLocation(Company company, String requestedLocation) {
        List<String> registeredLocations = getRegisteredLocations(company);

        if (registeredLocations.isEmpty()) {
            String billingAddress = trimToNull(company.getBillingAddress());
            if (billingAddress != null) return billingAddress;
            throw new IllegalStateException("Company profile has no registered work address");
        }

        String normalizedRequestedLocation = trimToNull(requestedLocation);
        if (normalizedRequestedLocation == null) {
            return registeredLocations.get(0);
        }

        return registeredLocations.stream()
                .filter(location -> location.equalsIgnoreCase(normalizedRequestedLocation))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Work address must be one of the registered company branches"));
    }

    private List<String> getRegisteredLocations(Company company) {
        String addresses = trimToNull(company.getAddresses());
        if (addresses == null) return List.of();

        try {
            List<Map<String, Object>> parsedAddresses = OBJECT_MAPPER.readValue(addresses, new TypeReference<>() {});
            return parsedAddresses.stream()
                    .map(this::formatCompanyAddress)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private String formatCompanyAddress(Map<String, Object> address) {
        String headOffice = asString(address.get("headOffice"));
        String detail = asString(address.get("detail"));
        String district = asString(address.get("district"));
        String province = asString(address.get("province"));

        String location = Stream.of(headOffice, detail, district, province)
                .filter(value -> value != null && !value.isBlank())
                .collect(Collectors.joining(", "));

        return location.isBlank() ? null : location;
    }

    private String asString(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        return text.isBlank() ? null : text;
    }

    private String fullName(User user) {
        return String.join(" ",
                firstPresent(user.getLastName(), ""),
                firstPresent(user.getFirstName(), "")).trim();
    }

    private String firstPresent(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
