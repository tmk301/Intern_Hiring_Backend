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
    @Query("select j from Job j left join fetch j.recruiter order by j.createdAt desc")
    List<Job> findAllByOrderByCreatedAtDesc();

    Page<Job> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            select j from Job j
            left join fetch j.recruiter
            where j.status = :status
              and j.hidden = false
              and j.deletedAt is null
            order by j.createdAt desc
            """)
    List<Job> findByStatusAndHiddenFalseAndDeletedAtIsNullOrderByCreatedAtDesc(@Param("status") JobStatus status);

    @Query("""
            select j from Job j
            left join fetch j.recruiter
            where j.status = :status
              and j.deletedAt is null
            order by j.createdAt desc
            """)
    List<Job> findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(@Param("status") JobStatus status);

    Page<Job> findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(JobStatus status, Pageable pageable);

    @Query("select j from Job j left join fetch j.recruiter where j.id = :id and j.deletedAt is null")
    Optional<Job> findByIdAndDeletedAtIsNull(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Job j left join fetch j.recruiter where j.id = :id and j.deletedAt is null")
    Optional<Job> findByIdAndDeletedAtIsNullForUpdate(@Param("id") Long id);

    @Query("""
            select j from Job j
            left join fetch j.recruiter r
            where r.id = :recruiterId
              and j.deletedAt is null
            order by j.createdAt desc
            """)
    List<Job> findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(@Param("recruiterId") Long recruiterId);

    @Query("""
            select j from Job j
            left join fetch j.recruiter r
            where r.id = :recruiterId
            order by j.createdAt desc
            """)
    List<Job> findByRecruiterIdOrderByCreatedAtDesc(@Param("recruiterId") Long recruiterId);

    Page<Job> findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long recruiterId, Pageable pageable);

    @Query("""
            select j from Job j
            left join fetch j.recruiter r
            where j.id = :id
              and r.id = :recruiterId
              and j.deletedAt is null
            """)
    Optional<Job> findByIdAndRecruiterIdAndDeletedAtIsNull(@Param("id") Long id, @Param("recruiterId") Long recruiterId);

    @Query("select j from Job j left join fetch j.recruiter where j.deletedAt is null order by j.createdAt desc")
    List<Job> findByDeletedAtIsNullOrderByCreatedAtDesc();

    Page<Job> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    @Query("""
            select j from Job j
            left join fetch j.recruiter
            where j.deletedAt is null
              and j.hidden = false
              and j.status = :status
            order by j.createdAt desc
            """)
    List<Job> findByDeletedAtIsNullAndHiddenFalseAndStatusOrderByCreatedAtDesc(@Param("status") JobStatus status);

    @Query("""
            select j from Job j
            left join fetch j.recruiter r
            where j.deletedAt is null
              and j.hidden = false
              and j.status = :status
              and (
                  j.viewCount > :minViews
                  or j.favoriteCount > :minFavorites
                  or (
                      j.viewCount > 0
                      and j.viewCount >= (
                          select coalesce(avg(j2.viewCount), 0)
                          from Job j2
                          where j2.deletedAt is null
                            and j2.hidden = false
                            and j2.status = :status
                      )
                      and exists (
                          select 1 from JobApplication ja
                          where ja.job = j
                      )
                  )
              )
            order by j.favoriteCount desc, j.viewCount desc, j.createdAt desc
            """)
    List<Job> findFeaturedJobs(@Param("status") JobStatus status, @Param("minViews") long minViews, @Param("minFavorites") long minFavorites);

    @Query("""
            select j.status as status,
                   count(j) as jobCount,
                   coalesce(sum(j.viewCount), 0) as totalViews,
                   coalesce(sum(j.favoriteCount), 0) as totalFavorites,
                   coalesce(avg(j.viewCount), 0) as avgViews,
                   coalesce(max(j.viewCount), 0) as maxViews
            from Job j
            where j.deletedAt is null
            group by j.status
            """)
    List<Object[]> summarizeJobsByStatus();

    List<Job> findByDeletedAtIsNullAndHiddenFalseAndApplicationDeadlineBefore(LocalDate date);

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
