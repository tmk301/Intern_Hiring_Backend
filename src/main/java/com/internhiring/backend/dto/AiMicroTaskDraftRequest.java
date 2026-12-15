package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AiMicroTaskDraftRequest(
        @NotBlank(message = "Job title is required") @Size(max = 200) String jobTitle,
        @Size(max = 8000) String description,
        List<String> evaluationFocusTags,
        @Size(max = 16) String language
) {
}
