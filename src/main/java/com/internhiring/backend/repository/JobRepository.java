package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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

    Page<Job> findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long recruiterId, Pageable pageable);

    Optional<Job> findByIdAndRecruiterIdAndDeletedAtIsNull(Long id, Long recruiterId);

    List<Job> findByDeletedAtIsNullOrderByCreatedAtDesc();

    Page<Job> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    List<Job> findByDeletedAtIsNullAndHiddenFalseAndStatusOrderByCreatedAtDesc(JobStatus status);

    @Query("""
            select j from Job j
            where j.deletedAt is null
              and j.hidden = false
              and j.status = :status
              and (j.viewCount > :minViews or j.favoriteCount > :minFavorites)
            order by j.favoriteCount desc, j.viewCount desc, j.createdAt desc
            """)
    List<Job> findFeaturedJobs(@Param("status") JobStatus status, @Param("minViews") long minViews, @Param("minFavorites") long minFavorites);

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
