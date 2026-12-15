package com.internhiring.backend.dto;

import java.time.LocalDateTime;

public record MicroTaskDefenseResponse(
        Long applicationId,
        String anonymousCode,
        String status,
        LocalDateTime defenseSubmittedAt,
        boolean defenseMissed,
        LocalDateTime slaDeadlineAt
) {
}
