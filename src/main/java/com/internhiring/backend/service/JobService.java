package com.internhiring.backend.service;

import com.internhiring.backend.dto.AdminJobRequest;
import com.internhiring.backend.dto.AdminJobResponse;
import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public Page<AdminJobResponse> getJobs(boolean includeTrash, Pageable pageable) {
        Page<Job> jobs = includeTrash
                ? jobRepository.findAllByOrderByCreatedAtDesc(pageable)
                : jobRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable);
        return jobs.map(this::toResponse);
    }

    @Transactional
    public AdminJobResponse createJob(AdminJobRequest request) {
        Job job = new Job();
        applyRequest(job, request);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setDeletedAt(null);
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public AdminJobResponse trashJob(Long id) {
        Job job = findJob(id);
        job.setDeletedAt(LocalDateTime.now());
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public AdminJobResponse restoreJob(Long id) {
        Job job = findJob(id);
        job.setDeletedAt(null);
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public void deleteJobPermanently(Long id) {
        Job job = findJob(id);
        if (job.getDeletedAt() == null) {
            throw new IllegalArgumentException("Trash job before permanent delete");
        }
        jobRepository.delete(job);
    }

    @Transactional
    public AdminJobResponse toggleHidden(Long id, boolean hidden) {
        Job job = findJob(id);
        job.setHidden(hidden);
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public JobResponse updateCoordinates(Long id, Double latitude, Double longitude) {
        Job job = findJob(id);
        job.setLatitude(latitude);
        job.setLongitude(longitude);
        return toPublicResponse(jobRepository.save(job));
    }

    @Transactional(readOnly = true)
    public Page<JobResponse> getAvailableJobs(Pageable pageable) {
        return jobRepository.findAvailablePublicJobs(JobStatus.APPROVED, LocalDate.now(), pageable)
                .map(this::toPublicResponse);
    }

    @Transactional(readOnly = true)
    public Page<JobResponse> getFeaturedJobs(Pageable pageable) {
        return jobRepository.findFeaturedJobs(
                JobStatus.APPROVED,
                LocalDate.now(),
                10L,
                5L,
                pageable
        ).map(this::toPublicResponse);
    }

    @Transactional
    public JobResponse getJobDetail(Long id) {
        Job job = findPublicJob(id);
        jobRepository.incrementViewCount(job.getId());
        Job updatedJob = findPublicJob(id);
        return toPublicResponse(updatedJob);
    }

    @Transactional(readOnly = true)
    public JobResponse getManagedJobDetail(Long id) {
        return toPublicResponse(findJob(id));
    }

    /** Persists hiding an expired job in an independent transaction so caller exceptions do not roll it back. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void hideExpiredJobInNewTransaction(Long jobId) {
        jobRepository.hideExpiredJob(jobId, LocalDate.now());
    }

    private Job findJob(Long id) {
        return jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
    }

    private Job findPublicJob(Long id) {
        Job job = jobRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        if (job.isHidden() || job.getStatus() != JobStatus.APPROVED
                || (job.getApplicationDeadline() != null && job.getApplicationDeadline().isBefore(LocalDate.now()))) {
            throw new ResourceNotFoundException("Job not found: " + id);
        }
        return job;
    }

    private void applyRequest(Job job, AdminJobRequest request) {
        if (request.applicationDeadline() != null && request.applicationDeadline().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Application deadline cannot be in the past");
        }

        User recruiter = null;
        if (request.recruiterId() != null) {
            recruiter = userRepository.findById(request.recruiterId())
                    .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found: " + request.recruiterId()));
            if (recruiter.getRole() != Role.RECRUITER) {
                throw new IllegalArgumentException("Assigned user must have RECRUITER role");
            }
        }

        job.setTitle(request.title().trim());
        job.setCompany(trimToNull(request.company()));
        job.setRecruiter(recruiter);
        job.setEmployerName(trimToNull(request.employerName()));
        job.setEmployerEmail(trimToNull(request.employerEmail()));
        job.setLocation(trimToNull(request.location()));
        job.setType(trimToNull(request.type()));
        job.setSalary(trimToNull(request.salary()));
        job.setCurrency(trimToNull(request.currency()));
        job.setMode(trimToNull(request.mode()));
        job.setExperience(trimToNull(request.experience()));
        job.setApplicationDeadline(request.applicationDeadline());
        job.setDescription(trimToNull(request.description()));
    }

    public AdminJobResponse toResponse(Job job) {
        User recruiter = job.getRecruiter();
        return new AdminJobResponse(
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                recruiter == null ? null : recruiter.getId(),
                firstPresent(job.getEmployerName(), recruiter == null ? null : fullName(recruiter)),
                firstPresent(job.getEmployerEmail(), recruiter == null ? null : recruiter.getEmail()),
                job.getLocation(),
                job.getType(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getExperience(),
                job.getLatitude(),
                job.getLongitude(),
                job.getApplicationDeadline(),
                job.getStatus(),
                job.isHidden(),
                job.getDescription(),
                job.getCreatedAt(),
                job.getDeletedAt());
    }

    // Chỉ trả về những việc làm đã được duyệt và chưa bị xóa (user)
    public JobResponse toPublicResponse(Job job) {
        User recruiter = job.getRecruiter();
        return new JobResponse(
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                firstPresent(job.getEmployerName(), recruiter == null ? null : fullName(recruiter)),
                firstPresent(job.getEmployerEmail(), recruiter == null ? null : recruiter.getEmail()),
                job.getLocation(),
                job.getType(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getExperience(),
                job.getDescription(),
                job.getLatitude(),
                job.getLongitude(),
                job.getApplicationDeadline(),
                job.getStatus(),
                job.isHidden(),
                recruiter == null ? null : recruiter.getId(),
                job.getViewCount(),
                job.getFavoriteCount(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getDeletedAt()
        );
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
