package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BlindCvFitCheckRequest(
        @NotNull(message = "Job id is required") Long jobId,
        @Size(max = 16) String language
) {
}
