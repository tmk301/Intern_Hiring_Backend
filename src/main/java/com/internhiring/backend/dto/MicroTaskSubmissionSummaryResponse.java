package com.internhiring.backend.dto;

import com.internhiring.backend.entity.AuthenticityLevel;

import java.time.LocalDateTime;
import java.util.List;

public record MicroTaskSubmissionSummaryResponse(
        LocalDateTime submittedAt,
        AuthenticityLevel authenticityLevel,
        List<String> authenticityFlags,
        boolean defenseAnswered,
        int totalPasteEvents,
        int maxPasteChars,
        int totalTabSwitches
) {
}
