package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RecruiterJobService {

    private final JobRepository jobRepository;

    @Transactional(readOnly = true)
    public List<RecruiterJobResponse> listJobs(User recruiter) {
        return jobRepository.findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(recruiter.getId())
                .stream()
                .map(RecruiterJobResponse::from)
                .toList();
    }

    @Transactional
    public RecruiterJobResponse createJob(User recruiter, RecruiterJobRequest request) {
        Job job = new Job();
        job.setRecruiter(recruiter);
        applyRequest(job, recruiter, request);
        job.setStatus(JobStatus.PENDING);
        job.setDeletedAt(null);
        return RecruiterJobResponse.from(jobRepository.save(job));
    }

    @Transactional
    public RecruiterJobResponse updateStatus(User recruiter, Long id, JobStatus status) {
        if (status != JobStatus.HIDDEN && status != JobStatus.PENDING) {
            throw new IllegalArgumentException("Recruiters can only hide jobs or resubmit them for review");
        }

        Job job = findOwnJob(recruiter, id);
        job.setStatus(status);
        job.setDeletedAt(null);
        return RecruiterJobResponse.from(jobRepository.save(job));
    }

    @Transactional
    public void trashJob(User recruiter, Long id) {
        Job job = findOwnJob(recruiter, id);
        job.setStatus(JobStatus.TRASHED);
        job.setDeletedAt(LocalDateTime.now());
        jobRepository.save(job);
    }

    private Job findOwnJob(User recruiter, Long id) {
        return jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(id, recruiter.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
    }

    private void applyRequest(Job job, User recruiter, RecruiterJobRequest request) {
        job.setTitle(request.title().trim());
        job.setCompany(trimToNull(request.company()));
        job.setEmployerName(firstPresent(trimToNull(request.employerName()), fullName(recruiter)));
        job.setEmployerEmail(recruiter.getEmail());
        job.setLocation(trimToNull(request.location()));
        job.setType(trimToNull(request.type()));
        job.setSalary(trimToNull(request.salary()));
        job.setDescription(trimToNull(request.description()));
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
