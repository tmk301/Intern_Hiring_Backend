package com.internhiring.backend.repository;

import com.internhiring.backend.entity.CandidateBlindCv;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CandidateBlindCvRepository extends JpaRepository<CandidateBlindCv, Long> {

    Optional<CandidateBlindCv> findFirstByUserIdAndActiveTrueOrderByUpdatedAtDesc(Long userId);

    List<CandidateBlindCv> findByUserIdAndActiveTrue(Long userId);
}
