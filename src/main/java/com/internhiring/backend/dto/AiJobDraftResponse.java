package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;

import java.util.List;

public record AiJobDraftResponse(
        String title,
        String description,
        String jobType,
        String workMode,
        String experience,
        String salaryRange,
        String currency,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags,
        int slaDays,
        String draftSource
) {
}
