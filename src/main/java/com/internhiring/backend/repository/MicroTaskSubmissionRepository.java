package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.MicroTaskSubmission;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MicroTaskSubmissionRepository extends JpaRepository<MicroTaskSubmission, Long> {

    Optional<MicroTaskSubmission> findByApplicationId(Long applicationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from MicroTaskSubmission s where s.application.id = :applicationId")
    Optional<MicroTaskSubmission> findByApplicationIdForUpdate(@Param("applicationId") Long applicationId);

    List<MicroTaskSubmission> findByApplicationIdIn(Collection<Long> applicationIds);

    @Query("""
            select s from MicroTaskSubmission s
            join fetch s.application a
            join fetch a.job j
            left join fetch j.recruiter
            join fetch a.applicant
            where a.status = :status
              and s.deadlineAt <= :deadlineCutoff
            order by j.recruiter.id asc, a.id asc
            """)
    List<MicroTaskSubmission> findAbandonedInProgressSubmissions(
            @Param("status") JobApplicationStatus status,
            @Param("deadlineCutoff") LocalDateTime deadlineCutoff);

    @Query("""
            select s from MicroTaskSubmission s
            join fetch s.application a
            join fetch a.job j
            left join fetch j.recruiter
            join fetch a.applicant
            where a.status = :status
              and s.defenseDeadlineAt is not null
              and s.defenseDeadlineAt <= :defenseDeadlineCutoff
            order by j.recruiter.id asc, a.id asc
            """)
    List<MicroTaskSubmission> findAbandonedAwaitingDefenseSubmissions(
            @Param("status") JobApplicationStatus status,
            @Param("defenseDeadlineCutoff") LocalDateTime defenseDeadlineCutoff);
}
