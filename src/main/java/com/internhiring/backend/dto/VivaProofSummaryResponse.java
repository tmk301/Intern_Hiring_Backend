package com.internhiring.backend.dto;

import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.AuthenticationVerdict;

import java.time.LocalDateTime;
import java.util.List;

/** Zero-Leak summary attached to CandidateApplicationResponse (never includes originalUrl or originalTitle). */
public record VivaProofSummaryResponse(
        Long proofId,
        ArtifactType artifactType,
        String blindTitle,
        Integer authenticityScore,
        AuthenticationVerdict verdict,
        List<String> authenticityFlags,
        LocalDateTime completedAt
) {
}
