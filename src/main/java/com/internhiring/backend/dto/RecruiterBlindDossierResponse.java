package com.internhiring.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.internhiring.backend.entity.BlindScreeningMode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record RecruiterBlindDossierResponse(
        Long applicationId,
        Long jobId,
        String jobTitle,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags,
        String anonymousCode,
        @JsonProperty("isBlind") boolean blind,
        boolean unmasked,
        LocalDateTime unmaskedAt,
        String applicationStatus,
        LocalDateTime appliedAt,
        LocalDateTime slaDeadlineAt,
        Long applicantId,
        String applicantName,
        String applicantEmail,
        String applicantPhone,
        String applicantAvatarUrl,
        String appliedCvUrl,
        BlindCvResponse blindCv,
        VivaSessionResponse authenticityProof,
        MicroTaskSubmissionRecruiterResponse microTaskSubmission,
        Map<String, Integer> rubricScores,
        String rubricNote
) {
}
