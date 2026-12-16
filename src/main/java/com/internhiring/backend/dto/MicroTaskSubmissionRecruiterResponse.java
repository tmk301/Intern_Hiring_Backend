package com.internhiring.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.internhiring.backend.entity.AuthenticityLevel;
import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.MicroTaskFormat;

import java.time.LocalDateTime;
import java.util.List;

public record MicroTaskSubmissionRecruiterResponse(
        Long applicationId,
        Long jobId,
        String anonymousCode,
        @JsonProperty("isBlind") boolean blind,
        boolean unmasked,
        LocalDateTime unmaskedAt,
        String applicationStatus,
        LocalDateTime slaDeadlineAt,
        Long applicantId,
        String applicantName,
        String applicantEmail,
        String applicantPhone,
        String applicantAvatarUrl,
        String appliedCvUrl,
        String taskTitle,
        MicroTaskFormat taskFormat,
        String codeLanguage,
        int durationMinutes,
        String evaluationRubric,
        LocalDateTime startedAt,
        LocalDateTime deadlineAt,
        LocalDateTime submittedAt,
        String content,
        AuthenticityLevel authenticityLevel,
        List<String> authenticityFlags,
        int totalPasteEvents,
        int maxPasteChars,
        int totalTabSwitches,
        String defenseQuestion,
        DefenseSource defenseSource,
        LocalDateTime defenseStartedAt,
        LocalDateTime defenseDeadlineAt,
        LocalDateTime defenseSubmittedAt,
        String defenseAnswer,
        List<SnapshotTimelineItem> snapshots
) {
    public record SnapshotTimelineItem(
            int seqNo,
            LocalDateTime capturedAt,
            int contentLength,
            int deltaChars,
            int pasteEventsDelta,
            int maxPasteCharsDelta,
            int tabSwitchesDelta,
            String contentSnapshot
    ) {
    }
}
