package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record UpdateRubricScoreRequest(
        @NotNull(message = "Rubric scores are required") Map<String, Integer> scores,
        @Size(max = 1000) String note
) {
}
