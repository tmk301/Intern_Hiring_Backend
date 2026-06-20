package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobFavorite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface JobFavoriteRepository extends JpaRepository<JobFavorite, Long> {
    List<JobFavorite> findByCandidateIdOrderByCreatedAtDesc(Long candidateId);

    Optional<JobFavorite> findByJobIdAndCandidateId(Long jobId, Long candidateId);

    boolean existsByJobIdAndCandidateId(Long jobId, Long candidateId);
}
