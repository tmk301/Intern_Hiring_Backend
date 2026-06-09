package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    boolean existsByJobIdAndApplicantId(Long jobId, Long applicantId);

    List<JobApplication> findByJobId(Long jobId);

    List<JobApplication> findByApplicantIdOrderByAppliedAtDesc(Long applicantId);

    List<JobApplication> findByApplicantIdAndStatusOrderByAppliedAtDesc(Long applicantId, JobApplicationStatus status);

}