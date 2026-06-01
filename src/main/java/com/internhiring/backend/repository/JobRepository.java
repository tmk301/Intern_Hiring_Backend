package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;


public interface JobRepository extends JpaRepository<Job, Long> {
    List<Job> findAllByOrderByCreatedAtDesc();

    List<Job> findByStatusOrderByCreatedAtDesc(JobStatus status);

    List<Job> findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus status);

    Optional<Job> findByIdAndDeletedAtIsNull(Long id);

    // Tìm các công việc do recruiter tạo và chưa bị xóa (deleted_at is null)
    List<Job> findByRecruiterIdAndDeletedAtIsNull(Long recruiterId);
}
