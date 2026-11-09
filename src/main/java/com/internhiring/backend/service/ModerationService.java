package com.internhiring.backend.service;

import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ModerationService {

    private static final JobStatus STATUS_PENDING_REVIEW = JobStatus.PENDING;

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<ModeratorJobResponse> getPendingJobs() {
        return jobRepository
                .findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(STATUS_PENDING_REVIEW)
                .stream()
                .map(this::toModeratorJobResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ModeratorJobResponse> getAllJobs() {
        return jobRepository
                .findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::toModeratorJobResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ModeratorJobResponse getJobDetail(Long jobId) {
        Job job = findActiveJob(jobId);
        return toModeratorJobResponse(job);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ModeratorJobResponse approveJob(Long jobId) {
        Job job = findActiveJobForUpdate(jobId);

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

        if (savedJob.getRecruiter() != null && savedJob.getRecruiter().getId() != null) {
            userRepository.promoteToTrustedIfEligible(
                    savedJob.getRecruiter().getId(),
                    JobStatus.APPROVED,
                    5L
            );
        }

        return toModeratorJobResponse(savedJob);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ModeratorJobResponse rejectJob(Long jobId) {
        Job job = findActiveJobForUpdate(jobId);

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
        return toModeratorJobResponse(savedJob);
    }

    @Transactional
    public ModeratorJobResponse toggleJobHidden(Long jobId, boolean hidden) {
        Job job = findActiveJobForUpdate(jobId);
        job.setHidden(hidden);
        job.setUpdatedAt(LocalDateTime.now());
        return toModeratorJobResponse(jobRepository.save(job));
    }

    @Transactional
    public ModeratorJobResponse trashJob(Long jobId) {
        Job job = findActiveJobForUpdate(jobId);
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

    private Job findActiveJobForUpdate(Long jobId) {
        return jobRepository.findByIdAndDeletedAtIsNullForUpdate(jobId)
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

    private ModeratorJobResponse toModeratorJobResponse(Job job) {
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
                job.getDeletedAt()
        );
    }

    private static String fullName(User user) {
        String firstName = user.getFirstName() != null ? user.getFirstName() : "";
        String lastName = user.getLastName() != null ? user.getLastName() : "";
        String fullName = (firstName + " " + lastName).trim();

        return fullName.isBlank() ? user.getEmail() : fullName;
    }
}
