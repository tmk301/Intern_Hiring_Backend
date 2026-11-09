package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobFavorite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface JobFavoriteRepository extends JpaRepository<JobFavorite, Long> {
    @Query("""
            select jf from JobFavorite jf
            join fetch jf.job j
            left join fetch j.recruiter
            where jf.candidate.id = :candidateId
            order by jf.createdAt desc
            """)
    List<JobFavorite> findByCandidateIdOrderByCreatedAtDesc(@Param("candidateId") Long candidateId);

    Optional<JobFavorite> findByJobIdAndCandidateId(Long jobId, Long candidateId);

    boolean existsByJobIdAndCandidateId(Long jobId, Long candidateId);
}
