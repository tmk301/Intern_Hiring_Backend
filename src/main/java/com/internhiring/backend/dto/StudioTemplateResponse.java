package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;

import java.time.LocalDateTime;
import java.util.List;

public record StudioTemplateResponse(
        Long id,
        String templateName,
        String jobType,
        String workMode,
        BlindScreeningMode blindScreeningMode,
        int slaDays,
        List<String> evaluationFocusTags,
        String descriptionMarkdown,
        LocalDateTime createdAt
) {
}
