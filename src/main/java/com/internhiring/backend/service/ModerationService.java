package com.internhiring.backend.service;

import com.internhiring.backend.dto.MicroTaskResponse;
import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.internhiring.backend.util.Translator;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class ModerationService {

    private static final JobStatus STATUS_PENDING_REVIEW = JobStatus.PENDING;

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final JobMicroTaskRepository jobMicroTaskRepository;

    @Autowired
    public ModerationService(
            JobRepository jobRepository,
            UserRepository userRepository,
            NotificationService notificationService,
            JobMicroTaskRepository jobMicroTaskRepository) {
        this.jobRepository = jobRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.jobMicroTaskRepository = jobMicroTaskRepository;
    }

    public ModerationService(
            JobRepository jobRepository,
            UserRepository userRepository,
            NotificationService notificationService) {
        this(jobRepository, userRepository, notificationService, null);
    }

    @Transactional(readOnly = true)
    public Page<ModeratorJobResponse> getPendingJobs(Pageable pageable) {
        Page<Job> jobs = jobRepository
                .findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(STATUS_PENDING_REVIEW, pageable);
        return mapToModeratorResponses(jobs);
    }

    @Transactional(readOnly = true)
    public Page<ModeratorJobResponse> getAllJobs(Pageable pageable) {
        Page<Job> jobs = jobRepository.findAllByOrderByCreatedAtDesc(pageable);
        return mapToModeratorResponses(jobs);
    }

    @Transactional(readOnly = true)
    public ModeratorJobResponse getJobDetail(Long jobId) {
        Job job = findActiveJob(jobId);
        return toModeratorJobResponse(job);
    }

    @Transactional
    public ModeratorJobResponse approveJob(Long jobId) {
        Job job = findActiveJob(jobId);

        if (!STATUS_PENDING_REVIEW.equals(job.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chi co the duyet JD dang cho duyet");
        }

        job.setStatus(JobStatus.APPROVED);
        job.setUpdatedAt(LocalDateTime.now());

        Job savedJob = jobRepository.save(job);
        notifyRecruiter(savedJob, 
                Translator.toLocale("notification.job_moderation_approved.title"),
                Translator.toLocale("notification.job_moderation_approved.desc", new Object[]{savedJob.getTitle()}),
                "JOB_APPROVED");

        User jobRecruiter = savedJob.getRecruiter();
        if (jobRecruiter != null) {
            Long recruiterId = jobRecruiter.getId();
            long approvedCount = jobRepository.countByRecruiterIdAndStatus(recruiterId, JobStatus.APPROVED);
            long rejectedCount = jobRepository.countByRecruiterIdAndStatus(recruiterId, JobStatus.REJECTED);

            if (approvedCount >= 5 && rejectedCount == 0) {
                userRepository.findById(recruiterId).ifPresent(recruiter -> {
                    if (!recruiter.isTrusted()) {
                        recruiter.setTrusted(true);
                        userRepository.save(recruiter);
                    }
                });
            }
        }

        return toModeratorJobResponse(savedJob);
    }

    @Transactional
    public ModeratorJobResponse rejectJob(Long jobId) {
        Job job = findActiveJob(jobId);

        if (!STATUS_PENDING_REVIEW.equals(job.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chi co the tu choi JD dang cho duyet");
        }

        job.setStatus(JobStatus.REJECTED);
        job.setUpdatedAt(LocalDateTime.now());

        Job savedJob = jobRepository.save(job);
        notifyRecruiter(savedJob, 
                Translator.toLocale("notification.job_moderation_rejected.title"),
                Translator.toLocale("notification.job_moderation_rejected.desc", new Object[]{savedJob.getTitle()}),
                "JOB_REJECTED");

        User jobRecruiter = savedJob.getRecruiter();
        if (jobRecruiter != null) {
            userRepository.findById(jobRecruiter.getId()).ifPresent(recruiter -> {
                if (recruiter.isTrusted()) {
                    recruiter.setTrusted(false);
                    userRepository.save(recruiter);
                }
            });
        }
        return toModeratorJobResponse(savedJob);
    }

    @Transactional
    public ModeratorJobResponse toggleJobHidden(Long jobId, boolean hidden) {
        Job job = findActiveJob(jobId);
        job.setHidden(hidden);
        job.setHiddenByModerator(hidden);
        job.setUpdatedAt(LocalDateTime.now());
        return toModeratorJobResponse(jobRepository.save(job));
    }

    @Transactional
    public ModeratorJobResponse trashJob(Long jobId) {
        Job job = findActiveJob(jobId);
        job.setDeletedAt(LocalDateTime.now());
        job.setUpdatedAt(LocalDateTime.now());
        return toModeratorJobResponse(jobRepository.save(job));
    }

    @Transactional
    public ModeratorJobResponse restoreJob(Long jobId) {
        Job job = findJob(jobId);
        job.setDeletedAt(null);
        job.setUpdatedAt(LocalDateTime.now());
        return toModeratorJobResponse(jobRepository.save(job));
    }

    @Transactional
    public void deleteJobPermanently(Long jobId) {
        Job job = findJob(jobId);
        if (job.getDeletedAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trash job before permanent delete");
        }
        jobRepository.delete(job);
    }

    private void notifyRecruiter(Job job, String title, String message, String type) {
        User recruiter = job.getRecruiter();
        if (recruiter != null) {
            notificationService.sendJobNotification(recruiter, job, title, message, type);
        }
    }

    private Job findActiveJob(Long jobId) {
        return jobRepository.findByIdAndDeletedAtIsNull(jobId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Khong tim thay JD"));
    }

    private Job findJob(Long jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Khong tim thay JD"));
    }

    private Page<ModeratorJobResponse> mapToModeratorResponses(Page<Job> jobs) {
        Map<Long, JobMicroTask> microTasksByJobId = loadMicroTasksByJobId(jobs.getContent());
        return jobs.map(job -> toModeratorJobResponse(job, microTasksByJobId.get(job.getId())));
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

    private ModeratorJobResponse toModeratorJobResponse(Job job) {
        JobMicroTask microTask = (jobMicroTaskRepository != null && job.getId() != null)
                ? jobMicroTaskRepository.findByJobId(job.getId()).orElse(null)
                : null;
        return toModeratorJobResponse(job, microTask);
    }

    private ModeratorJobResponse toModeratorJobResponse(Job job, JobMicroTask microTask) {
        User recruiter = job.getRecruiter();

        return new ModeratorJobResponse(
                job.getId(),
                job.getTitle(),
                job.getDescription(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getType(),
                job.getExperience(),
                job.getLatitude(),
                job.getLongitude(),
                job.getStatus() != null ? job.getStatus().name() : null,
                job.isHidden(),
                recruiter != null ? recruiter.getId() : null,
                recruiter != null ? fullName(recruiter) : null,
                job.getEmployerName(),
                job.getEmployerEmail(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getDeletedAt(),
                job.getSlaDays(),
                job.isBlindModeEnabled(),
                MicroTaskResponse.from(microTask),
                job.resolveEffectiveBlindScreeningMode(),
                RecruiterJobResponse.parseFocusTags(job.getEvaluationFocusTags())
        );
    }

    private static String fullName(User user) {
        String firstName = user.getFirstName() != null ? user.getFirstName() : "";
        String lastName = user.getLastName() != null ? user.getLastName() : "";
        String fullName = (firstName + " " + lastName).trim();

        return fullName.isBlank() ? user.getEmail() : fullName;
    }
}
