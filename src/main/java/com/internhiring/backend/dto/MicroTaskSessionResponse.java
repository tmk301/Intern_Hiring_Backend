package com.internhiring.backend.dto;

import com.internhiring.backend.entity.MicroTaskFormat;

import java.time.LocalDateTime;

public record MicroTaskSessionResponse(
        Long applicationId,
        Long jobId,
        String anonymousCode,
        String status,
        boolean resumed,
        String title,
        String prompt,
        MicroTaskFormat taskFormat,
        String codeLanguage,
        String starterCode,
        int durationMinutes,
        String draftContent,
        int lastSeqNo,
        LocalDateTime serverTime,
        LocalDateTime startedAt,
        LocalDateTime deadlineAt,
        long remainingSeconds,
        String defenseQuestion,
        LocalDateTime defenseDeadlineAt,
        Long defenseRemainingSeconds
) {
}
