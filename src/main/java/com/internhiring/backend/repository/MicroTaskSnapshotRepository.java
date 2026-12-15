package com.internhiring.backend.repository;

import com.internhiring.backend.entity.MicroTaskSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MicroTaskSnapshotRepository extends JpaRepository<MicroTaskSnapshot, Long> {

    List<MicroTaskSnapshot> findBySubmissionIdOrderBySeqNoAsc(Long submissionId);

    Optional<MicroTaskSnapshot> findTopBySubmissionIdOrderBySeqNoDesc(Long submissionId);

    boolean existsBySubmissionIdAndSeqNo(Long submissionId, int seqNo);

    long countBySubmissionId(Long submissionId);
}
