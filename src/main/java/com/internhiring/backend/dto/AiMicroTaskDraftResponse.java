package com.internhiring.backend.dto;

import com.internhiring.backend.entity.MicroTaskFormat;

public record AiMicroTaskDraftResponse(
        String title,
        MicroTaskFormat taskFormat,
        String codeLanguage,
        int durationMinutes,
        String prompt,
        String starterCode,
        String fallbackDefenseQuestion,
        String evaluationRubric,
        String draftSource
) {
}
