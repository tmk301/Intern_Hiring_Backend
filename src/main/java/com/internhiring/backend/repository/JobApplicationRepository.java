package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    boolean existsByJobIdAndApplicantId(Long jobId, Long applicantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select ja from JobApplication ja
            join fetch ja.job j
            join fetch ja.applicant u
            where ja.id = :id
            """)
    Optional<JobApplication> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select ja from JobApplication ja
            join fetch ja.job j
            join fetch ja.applicant u
            where j.id = :jobId
            order by ja.appliedAt desc
            """)
    List<JobApplication> findByJobId(@Param("jobId") Long jobId);

    Page<JobApplication> findByJobId(Long jobId, Pageable pageable);

    @Query("""
            select ja from JobApplication ja
            join fetch ja.job j
            join fetch ja.applicant u
            where u.id = :applicantId
            order by ja.appliedAt desc
            """)
    List<JobApplication> findByApplicantIdOrderByAppliedAtDesc(@Param("applicantId") Long applicantId);

    Page<JobApplication> findByApplicantIdOrderByAppliedAtDesc(Long applicantId, Pageable pageable);

    @Query("""
            select ja from JobApplication ja
            join fetch ja.job j
            join fetch ja.applicant u
            where u.id = :applicantId
              and ja.status = :status
            order by ja.appliedAt desc
            """)
    List<JobApplication> findByApplicantIdAndStatusOrderByAppliedAtDesc(
            @Param("applicantId") Long applicantId,
            @Param("status") JobApplicationStatus status);

    Page<JobApplication> findByApplicantIdAndStatusOrderByAppliedAtDesc(Long applicantId, JobApplicationStatus status, Pageable pageable);

    @Query("""
            select ja.status as status, count(ja) as applicationCount
            from JobApplication ja
            join ja.job j
            where j.recruiter.id = :recruiterId
              and j.deletedAt is null
            group by ja.status
            """)
    List<Object[]> countApplicationsByStatusForRecruiter(@Param("recruiterId") Long recruiterId);
}
