package com.internhiring.backend.dto;

import com.internhiring.backend.entity.MicroTaskFormat;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MicroTaskRequest(
        @NotBlank(message = "Micro-task title is required") @Size(max = 200) String title,
        @NotBlank(message = "Micro-task prompt is required") @Size(max = 20000) String prompt,
        @NotNull(message = "Micro-task format is required") MicroTaskFormat taskFormat,
        @Size(max = 40) String codeLanguage,
        @Size(max = 20000) String starterCode,
        @Min(value = 10, message = "Duration must be between 10 and 45 minutes") @Max(value = 45, message = "Duration must be between 10 and 45 minutes") Integer durationMinutes,
        @NotBlank(message = "Fallback defense question is required") @Size(max = 1000) String fallbackDefenseQuestion,
        @Size(max = 5000) String evaluationRubric
) {
}
