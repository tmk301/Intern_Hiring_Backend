package com.internhiring.backend.repository;

import com.internhiring.backend.entity.JobMicroTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobMicroTaskRepository extends JpaRepository<JobMicroTask, Long> {

    Optional<JobMicroTask> findByJobId(Long jobId);

    List<JobMicroTask> findByJobIdIn(Collection<Long> jobIds);

    void deleteByJobId(Long jobId);
}
