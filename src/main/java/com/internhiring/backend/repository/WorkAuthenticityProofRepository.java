package com.internhiring.backend.repository;

import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface WorkAuthenticityProofRepository extends JpaRepository<WorkAuthenticityProof, Long> {

    List<WorkAuthenticityProof> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<WorkAuthenticityProof> findByIdAndUserId(Long id, Long userId);

    long countByUserIdAndPracticeFalseAndStatusIn(Long userId, Collection<VivaProofStatus> statuses);

    @Modifying
    @Query("DELETE FROM WorkAuthenticityProof p WHERE p.practice = true AND p.createdAt < :cutoff")
    int deleteExpiredPracticeProofs(@Param("cutoff") LocalDateTime cutoff);

    @Modifying
    @Query("DELETE FROM WorkAuthenticityProof p WHERE p.status = com.internhiring.backend.entity.VivaProofStatus.IN_VIVA AND p.createdAt < :cutoff AND NOT EXISTS (SELECT 1 FROM JobApplication ja WHERE ja.authenticityProof = p)")
    int deleteAbandonedInVivaProofs(@Param("cutoff") LocalDateTime cutoff);
}
