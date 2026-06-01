package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus; // Import enum của bạn
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecruiterJobService {

    private final JobRepository jobRepository;

    @Transactional(readOnly = true)
    public List<RecruiterJobResponse> listJobs(User user) {
        List<Job> jobs = jobRepository.findByRecruiterIdAndDeletedAtIsNull(user.getId());

        return jobs.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public RecruiterJobResponse createJob(User user, RecruiterJobRequest request) {
        Job job = new Job();
        job.setRecruiter(user); // Map với khóa ngoại recruiter_id
        job.setTitle(request.getTitle());
        job.setCompany(request.getCompany());
        job.setEmployerName(request.getEmployerName());

        // Nếu Frontend không gửi employerEmail thì lấy mặc định từ tài khoản Recruiter
        if (request.getEmployerEmail() != null && !request.getEmployerEmail().isEmpty()) {
            job.setEmployerEmail(request.getEmployerEmail());
        } else {
            job.setEmployerEmail(user.getEmail());
        }

        job.setLocation(request.getLocation());
        job.setType(request.getType());
        job.setSalary(request.getSalary());
        job.setDescription(request.getDescription());

        // Gán Enum trạng thái mặc định (Giả sử bạn có Enum ACTIVE)
        job.setStatus(JobStatus.ACTIVE);
        job.setCreatedAt(LocalDateTime.now());

        job = jobRepository.save(job);
        return mapToResponse(job);
    }

    @Transactional
    public RecruiterJobResponse updateJobStatus(Long id, User user, String status) {
        Job job = getJobOwnedByRecruiter(id, user.getId());

        // Convert chuỗi từ FE gửi lên thành Enum JobStatus
        job.setStatus(JobStatus.valueOf(status.toUpperCase()));
        job.setUpdatedAt(LocalDateTime.now());

        jobRepository.save(job);
        return mapToResponse(job);
    }

    @Transactional
    public void deleteJob(Long id, User user) {
        Job job = getJobOwnedByRecruiter(id, user.getId());

        // Soft delete: Cập nhật deleted_at và chuyển trạng thái sang DELETED (hoặc TRASHED, HIDDEN tuỳ Enum của bạn)
        job.setDeletedAt(LocalDateTime.now());
        // Nếu trong JobStatus của bạn có trạng thái DELETED:
        // job.setStatus(JobStatus.DELETED);

        jobRepository.save(job);
    }

    // --- Helper Methods ---

    private Job getJobOwnedByRecruiter(Long jobId, Long recruiterId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Job not found"));

        // Xác thực công việc này thuộc về đúng Recruiter đang gọi API
        if (!job.getRecruiter().getId().equals(recruiterId)) {
            throw new IllegalArgumentException("You don't have permission to modify this job");
        }
        return job;
    }

    private RecruiterJobResponse mapToResponse(Job job) {
        RecruiterJobResponse response = new RecruiterJobResponse();
        response.setId(job.getId());
        response.setTitle(job.getTitle());
        response.setCompany(job.getCompany());
        response.setEmployer_name(job.getEmployerName());
        response.setEmployer_email(job.getEmployerEmail());
        response.setLocation(job.getLocation());
        response.setType(job.getType());
        response.setSalary(job.getSalary());
        response.setDescription(job.getDescription());

        // Chuyển Enum thành String để trả về FE
        response.setStatus(job.getStatus() != null ? job.getStatus().name() : null);

        response.setCreated_at(job.getCreatedAt() != null ? job.getCreatedAt().toString() : null);
        response.setUpdated_at(job.getUpdatedAt() != null ? job.getUpdatedAt().toString() : null);
        response.setDeleted_at(job.getDeletedAt() != null ? job.getDeletedAt().toString() : null);

        return response;
    }
}