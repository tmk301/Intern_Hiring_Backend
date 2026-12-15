package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record StudioTemplateRequest(
        @NotBlank(message = "Template name is required") @Size(max = 120) String templateName,
        @Size(max = 40) String jobType,
        @Size(max = 40) String workMode,
        BlindScreeningMode blindScreeningMode,
        Integer slaDays,
        List<String> evaluationFocusTags,
        @Size(max = 15000) String descriptionMarkdown
) {
}
