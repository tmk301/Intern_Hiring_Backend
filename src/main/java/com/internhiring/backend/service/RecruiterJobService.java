package com.internhiring.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.JobChangeLogResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobChangeLog;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;
import com.internhiring.backend.util.Translator;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class RecruiterJobService {

    private final JobRepository jobRepository;
    private final JobChangeLogRepository jobChangeLogRepository;
    private final CompanyRepository companyRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Transactional(readOnly = true)
    public Page<RecruiterJobResponse> listJobs(User recruiter, boolean includeTrash, Pageable pageable) {
        Page<Job> jobs = includeTrash
                ? jobRepository.findByRecruiterIdOrderByCreatedAtDesc(recruiter.getId(), pageable)
                : jobRepository.findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(recruiter.getId(), pageable);
        return jobs.map(RecruiterJobResponse::from);
    }

    @Transactional
    public RecruiterJobResponse createJob(User recruiter, RecruiterJobRequest request) {
        Job job = new Job();
        job.setRecruiter(recruiter);
        applyRequest(job, recruiter, request);

        job.setStatus(moderationStatus(recruiter, job));

        job.setHidden(false);
        job.setDeletedAt(null);

        Job savedJob = jobRepository.save(job);
        notifyJobCreated(recruiter, savedJob);
        return RecruiterJobResponse.from(savedJob);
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
    private JobStatus moderationStatus(User recruiter, Job job) {
        boolean hasBlacklistedKeywords = containsBlacklistedKeywords(job.getTitle())
                || containsBlacklistedKeywords(job.getDescription());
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
        job.setHidden(hidden);
        return RecruiterJobResponse.from(jobRepository.save(job));
    }

    @Transactional
    public RecruiterJobResponse updateJob(User recruiter, Long id, RecruiterJobRequest request) {
        Job job = findOwnJob(recruiter, id);
        LocalDate previousDeadline = job.getApplicationDeadline();
        Map<String, Object> previousData = snapshotJob(job);

        applyRequest(job, recruiter, request);
        job.setDeletedAt(null);

        // Extending an expired deadline unhides the job unless a moderator explicitly hid it.
        boolean wasExpired = previousDeadline != null && previousDeadline.isBefore(LocalDate.now());
        boolean nowOpen = job.getApplicationDeadline() == null || !job.getApplicationDeadline().isBefore(LocalDate.now());
        if (wasExpired && nowOpen && job.isHidden() && !job.isHiddenByModerator()) {
            job.setHidden(false);
        }

        Map<String, Object> newData = snapshotJob(job);
        List<String> changedFields = changedFields(previousData, newData);
        if (!changedFields.isEmpty()) {
            saveChangeLog(job, recruiter, previousData, newData, changedFields);
            // Edited content is re-moderated so an approved job cannot be swapped for unreviewed content.
            JobStatus previousStatus = job.getStatus();
            job.setStatus(moderationStatus(recruiter, job));
            if (previousStatus != job.getStatus() && job.getStatus() == JobStatus.PENDING) {
                notifyJobCreated(recruiter, job);
            }
        }

        return RecruiterJobResponse.from(jobRepository.save(job));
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
        job.setDeletedAt(null);
        return RecruiterJobResponse.from(jobRepository.save(job));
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

    private Map<String, Object> snapshotJob(Job job) {
        return Map.of(
                "title", valueOrEmpty(job.getTitle()),
                "location", valueOrEmpty(job.getLocation()),
                "type", valueOrEmpty(job.getType()),
                "salary", valueOrEmpty(job.getSalary()),
                "currency", valueOrEmpty(job.getCurrency()),
                "mode", valueOrEmpty(job.getMode()),
                "experience", valueOrEmpty(job.getExperience()),
                "applicationDeadline", job.getApplicationDeadline() == null ? "" : job.getApplicationDeadline().toString(),
                "description", valueOrEmpty(job.getDescription())
        );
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

    private void applyRequest(Job job, User recruiter, RecruiterJobRequest request) {
        if (request.applicationDeadline() != null && request.applicationDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Application deadline cannot be in the past");
        }

        Company company = companyRepository.findByRecruiterId(recruiter.getId())
                .orElseThrow(() -> new IllegalStateException("Company profile must be approved before posting jobs"));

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
