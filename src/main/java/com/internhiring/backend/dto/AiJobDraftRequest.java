package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiJobDraftRequest(
        @NotBlank(message = "Brief is required") @Size(max = 1500) String brief,
        @Size(max = 10) String language
) {
}
