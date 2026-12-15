package com.internhiring.backend.repository;

import com.internhiring.backend.entity.ProcessedWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface ProcessedWebhookEventRepository extends JpaRepository<ProcessedWebhookEvent, String> {

    @Modifying
    @Query("DELETE FROM ProcessedWebhookEvent e WHERE e.processedAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
