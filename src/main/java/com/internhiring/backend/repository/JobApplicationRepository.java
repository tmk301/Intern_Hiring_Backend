package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {

    interface OverdueJobCountProjection {
        Long getJobId();

        String getJobTitle();

        long getOverdueCount();
    }

    boolean existsByJobIdAndApplicantId(Long jobId, Long applicantId);

    Optional<JobApplication> findByJobIdAndApplicantId(Long jobId, Long applicantId);

    boolean existsByJobIdAndAnonymousCode(Long jobId, String anonymousCode);

    boolean existsByAuthenticityProofIdAndStatusIn(Long authenticityProofId, Collection<JobApplicationStatus> statuses);

    List<JobApplication> findByJobId(Long jobId);

    Page<JobApplication> findByJobId(Long jobId, Pageable pageable);

    List<JobApplication> findByApplicantIdOrderByAppliedAtDesc(Long applicantId);

    Page<JobApplication> findByApplicantIdOrderByAppliedAtDesc(Long applicantId, Pageable pageable);

    List<JobApplication> findByApplicantIdAndStatusOrderByAppliedAtDesc(Long applicantId, JobApplicationStatus status);

    Page<JobApplication> findByApplicantIdAndStatusOrderByAppliedAtDesc(Long applicantId, JobApplicationStatus status, Pageable pageable);

    @Query("""
            select a from JobApplication a
            join fetch a.job j
            join fetch j.recruiter r
            where a.status in :statuses
              and a.slaDeadlineAt is not null
              and a.slaReminderSent = false
              and a.slaDeadlineAt > :now
              and a.slaDeadlineAt <= :reminderCutoff
            order by j.recruiter.id asc, a.id asc
            """)
    List<JobApplication> findApplicationsNeedingSlaReminder(
            @Param("statuses") Collection<JobApplicationStatus> statuses,
            @Param("now") LocalDateTime now,
            @Param("reminderCutoff") LocalDateTime reminderCutoff);

    @Query("""
            select a from JobApplication a
            join fetch a.job j
            join fetch j.recruiter r
            join fetch a.applicant
            where a.status in :statuses
              and a.slaDeadlineAt is not null
              and a.slaDeadlineAt <= :now
            order by j.recruiter.id asc, a.id asc
            """)
    List<JobApplication> findApplicationsPastSlaDeadline(
            @Param("statuses") Collection<JobApplicationStatus> statuses,
            @Param("now") LocalDateTime now);

    @Query("""
            select a from JobApplication a
            join fetch a.job j
            join fetch j.recruiter r
            join fetch a.applicant
            where a.status = :status
              and a.slaOverdueAt is not null
              and a.slaOverdueAt <= :graceCutoff
            order by j.recruiter.id asc, a.id asc
            """)
    List<JobApplication> findOverdueApplicationsPastGrace(
            @Param("status") JobApplicationStatus status,
            @Param("graceCutoff") LocalDateTime graceCutoff);

    @Query("""
            select distinct j.id from JobApplication a
            join a.job j
            where j.recruiter.id = :recruiterId
              and a.status = :status
            order by j.id asc
            """)
    List<Long> findDistinctJobIdsByRecruiterIdAndStatus(
            @Param("recruiterId") Long recruiterId,
            @Param("status") JobApplicationStatus status);

    long countByJobRecruiterIdAndStatusIn(Long recruiterId, Collection<JobApplicationStatus> statuses);

    long countByJobRecruiterIdAndStatus(Long recruiterId, JobApplicationStatus status);

    @Query("""
            select count(a.id) from JobApplication a
            join a.job j
            where j.recruiter.id = :recruiterId
              and a.status in :statuses
              and a.slaDeadlineAt is not null
              and a.slaDeadlineAt > :now
              and a.slaDeadlineAt <= :cutoff
            """)
    long countDueSoonByRecruiterId(
            @Param("recruiterId") Long recruiterId,
            @Param("statuses") Collection<JobApplicationStatus> statuses,
            @Param("now") LocalDateTime now,
            @Param("cutoff") LocalDateTime cutoff);

    @Query("""
            select j.id as jobId, j.title as jobTitle, count(a.id) as overdueCount
            from JobApplication a
            join a.job j
            where j.recruiter.id = :recruiterId
              and a.status = :status
            group by j.id, j.title
            order by count(a.id) desc, j.id asc
            """)
    List<OverdueJobCountProjection> findOverdueJobSummariesByRecruiterId(
            @Param("recruiterId") Long recruiterId,
            @Param("status") JobApplicationStatus status);

}