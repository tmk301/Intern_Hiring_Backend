package com.internhiring.backend.dto;

import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.AuthenticationVerdict;
import com.internhiring.backend.entity.VivaProofStatus;

import java.time.LocalDateTime;
import java.util.List;

public record VivaSessionResponse(
        Long proofId,
        ArtifactType artifactType,
        String originalUrl,
        String originalTitle,
        String blindTitle,
        List<String> techStack,
        String anonymousArchitectureDigest,
        VivaProofStatus status,
        int currentTurn,
        int totalTurns,
        LocalDateTime turnDeadlineAt,
        VivaTurnResponse currentQuestion,
        List<VivaTurnResponse> turns,
        int totalPasteEvents,
        int maxPasteChars,
        int totalTabSwitches,
        int fullscreenExitCount,
        Long avgFirstKeyLatencyMs,
        Integer authenticityScore,
        AuthenticationVerdict verdict,
        VivaScoreBreakdown scoreBreakdown,
        List<String> authenticityFlags,
        LocalDateTime startedAt,
        LocalDateTime completedAt,
        boolean practiceMode
) {
    public VivaSessionResponse(
            Long proofId,
            ArtifactType artifactType,
            String originalUrl,
            String originalTitle,
            String blindTitle,
            List<String> techStack,
            String anonymousArchitectureDigest,
            VivaProofStatus status,
            int currentTurn,
            int totalTurns,
            LocalDateTime turnDeadlineAt,
            VivaTurnResponse currentQuestion,
            List<VivaTurnResponse> turns,
            int totalPasteEvents,
            int maxPasteChars,
            int totalTabSwitches,
            int fullscreenExitCount,
            Long avgFirstKeyLatencyMs,
            Integer authenticityScore,
            AuthenticationVerdict verdict,
            VivaScoreBreakdown scoreBreakdown,
            List<String> authenticityFlags,
            LocalDateTime startedAt,
            LocalDateTime completedAt
    ) {
        this(proofId, artifactType, originalUrl, originalTitle, blindTitle, techStack,
                anonymousArchitectureDigest, status, currentTurn, totalTurns, turnDeadlineAt,
                currentQuestion, turns, totalPasteEvents, maxPasteChars, totalTabSwitches,
                fullscreenExitCount, avgFirstKeyLatencyMs, authenticityScore, verdict,
                scoreBreakdown, authenticityFlags, startedAt, completedAt, false);
    }

    /** Zero-Leak projection for Recruiter Round-1 dossier before unmasking. */
    public VivaSessionResponse toMaskedRecruiterView() {
        return new VivaSessionResponse(
                proofId,
                artifactType,
                null,
                null,
                blindTitle,
                techStack,
                anonymousArchitectureDigest,
                status,
                currentTurn,
                totalTurns,
                turnDeadlineAt,
                currentQuestion,
                turns,
                totalPasteEvents,
                maxPasteChars,
                totalTabSwitches,
                fullscreenExitCount,
                avgFirstKeyLatencyMs,
                authenticityScore,
                verdict,
                scoreBreakdown,
                authenticityFlags,
                startedAt,
                completedAt,
                practiceMode
        );
    }
}
