package com.internhiring.backend.repository;

import com.internhiring.backend.entity.AiStudioUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface AiStudioUsageLogRepository extends JpaRepository<AiStudioUsageLog, Long> {

    long countByUserIdAndActionTypeAndCreatedAtAfter(Long userId, String actionType, LocalDateTime since);

    @Modifying
    @Query("DELETE FROM AiStudioUsageLog l WHERE l.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
