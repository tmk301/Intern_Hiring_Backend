package com.internhiring.backend.repository;

import com.internhiring.backend.entity.WorkVivaTurn;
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
public interface WorkVivaTurnRepository extends JpaRepository<WorkVivaTurn, Long> {

    List<WorkVivaTurn> findByProofIdOrderByTurnNumberAsc(Long proofId);

    Optional<WorkVivaTurn> findByProofIdAndTurnNumber(Long proofId, Integer turnNumber);

    List<WorkVivaTurn> findByProofIdInOrderByProofIdAscTurnNumberAsc(Collection<Long> proofIds);

    @Modifying
    @Query("DELETE FROM WorkVivaTurn t WHERE t.proof.id IN (SELECT p.id FROM WorkAuthenticityProof p WHERE p.practice = true AND p.createdAt < :cutoff)")
    int deleteTurnsForExpiredPracticeProofs(@Param("cutoff") LocalDateTime cutoff);

    @Modifying
    @Query("DELETE FROM WorkVivaTurn t WHERE t.proof.id IN (SELECT p.id FROM WorkAuthenticityProof p WHERE p.status = com.internhiring.backend.entity.VivaProofStatus.IN_VIVA AND p.createdAt < :cutoff AND NOT EXISTS (SELECT 1 FROM JobApplication ja WHERE ja.authenticityProof = p))")
    int deleteTurnsForAbandonedInVivaProofs(@Param("cutoff") LocalDateTime cutoff);
}
