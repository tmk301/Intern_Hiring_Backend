package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface JobRepository extends JpaRepository<Job, Long> {
    List<Job> findAllByOrderByCreatedAtDesc();

    Page<Job> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<Job> findByStatusAndHiddenFalseAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus status);

    List<Job> findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus status);

    Page<Job> findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus status, Pageable pageable);

    Optional<Job> findByIdAndDeletedAtIsNull(Long id);

    List<Job> findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long recruiterId);

    List<Job> findByRecruiterIdOrderByCreatedAtDesc(Long recruiterId);

    Page<Job> findByRecruiterIdOrderByCreatedAtDesc(Long recruiterId, Pageable pageable);

    Page<Job> findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long recruiterId, Pageable pageable);

    Optional<Job> findByIdAndRecruiterIdAndDeletedAtIsNull(Long id, Long recruiterId);

    Optional<Job> findByIdAndRecruiterId(Long id, Long recruiterId);

    long countByRecruiterIdAndHiddenFalseAndDeletedAtIsNull(Long recruiterId);

    List<Job> findByDeletedAtIsNullOrderByCreatedAtDesc();

    Page<Job> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    List<Job> findByDeletedAtIsNullAndHiddenFalseAndStatusOrderByCreatedAtDesc(JobStatus status);

    @Query(
            value = """
                    select j from Job j
                    left join Company c on c.recruiter = j.recruiter
                    where j.deletedAt is null
                      and j.hidden = false
                      and j.status = :status
                      and (j.applicationDeadline is null or j.applicationDeadline >= :today)
                    order by
                      case
                        when c.postingBlockedBySla = true then 4
                        when j.blindModeEnabled = true
                             and (c.id is null or c.slaTotalEvaluated = 0 or (c.slaOnTimeCount * 100) >= (c.slaTotalEvaluated * 80)) then 1
                        when (c.id is null or c.slaTotalEvaluated = 0 or (c.slaOnTimeCount * 100) >= (c.slaTotalEvaluated * 80)) then 2
                        else 3
                      end asc,
                      j.createdAt desc,
                      j.id desc
                    """,
            countQuery = """
                    select count(j) from Job j
                    where j.deletedAt is null
                      and j.hidden = false
                      and j.status = :status
                      and (j.applicationDeadline is null or j.applicationDeadline >= :today)
                    """
    )
    Page<Job> findAvailablePublicJobs(@Param("status") JobStatus status, @Param("today") LocalDate today, Pageable pageable);

    @Query(
            value = """
                    select j from Job j
                    left join Company c on c.recruiter = j.recruiter
                    where j.deletedAt is null
                      and j.hidden = false
                      and j.status = :status
                      and (j.applicationDeadline is null or j.applicationDeadline >= :today)
                      and (j.viewCount > :minViews or j.favoriteCount > :minFavorites)
                    order by
                      case when c.postingBlockedBySla = true then 1 else 0 end asc,
                      j.favoriteCount desc,
                      j.viewCount desc,
                      j.createdAt desc,
                      j.id desc
                    """,
            countQuery = """
                    select count(j) from Job j
                    where j.deletedAt is null
                      and j.hidden = false
                      and j.status = :status
                      and (j.applicationDeadline is null or j.applicationDeadline >= :today)
                      and (j.viewCount > :minViews or j.favoriteCount > :minFavorites)
                    """
    )
    Page<Job> findFeaturedJobs(
            @Param("status") JobStatus status,
            @Param("today") LocalDate today,
            @Param("minViews") long minViews,
            @Param("minFavorites") long minFavorites,
            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j where j.id = :id")
    Optional<Job> findByIdForUpdate(@Param("id") Long id);

    List<Job> findByDeletedAtIsNullAndHiddenFalseAndApplicationDeadlineBefore(LocalDate date);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Job j set j.hidden = true where j.deletedAt is null and j.hidden = false and j.applicationDeadline < :today")
    int hideExpiredJobs(@Param("today") LocalDate today);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Job j set j.hidden = true where j.id = :id and j.deletedAt is null and j.hidden = false and j.applicationDeadline < :today")
    int hideExpiredJob(@Param("id") Long id, @Param("today") LocalDate today);

    List<Job> findByDeletedAtBefore(LocalDateTime cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Job j set j.viewCount = j.viewCount + 1 where j.id = :id")
    int incrementViewCount(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Job j set j.favoriteCount = j.favoriteCount + 1 where j.id = :id")
    int incrementFavoriteCount(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Job j set j.favoriteCount = case when j.favoriteCount > 0 then j.favoriteCount - 1 else 0 end where j.id = :id")
    int decrementFavoriteCount(@Param("id") Long id);
    
    long countByRecruiterIdAndStatus(Long recruiterId, JobStatus status);
}
