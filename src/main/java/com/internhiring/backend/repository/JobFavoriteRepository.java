package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobFavorite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface JobFavoriteRepository extends JpaRepository<JobFavorite, Long> {
    List<JobFavorite> findByCandidateIdOrderByCreatedAtDesc(Long candidateId);

    Optional<JobFavorite> findByJobIdAndCandidateId(Long jobId, Long candidateId);

    boolean existsByJobIdAndCandidateId(Long jobId, Long candidateId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from JobFavorite f where f.job.id = :jobId and f.candidate.id = :candidateId")
    int deleteByJobIdAndCandidateId(@Param("jobId") Long jobId, @Param("candidateId") Long candidateId);
}
