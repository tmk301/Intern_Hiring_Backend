package com.internhiring.backend.dto;

import com.internhiring.backend.entity.DefenseSource;

import java.time.LocalDateTime;

public record MicroTaskSubmitResponse(
        Long applicationId,
        String anonymousCode,
        String status,
        LocalDateTime submittedAt,
        String defenseQuestion,
        DefenseSource defenseSource,
        LocalDateTime defenseStartedAt,
        LocalDateTime defenseDeadlineAt,
        long defenseRemainingSeconds
) {
}
