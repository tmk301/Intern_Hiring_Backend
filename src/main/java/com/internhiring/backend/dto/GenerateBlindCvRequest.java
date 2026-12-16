package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record GenerateBlindCvRequest(
        @NotBlank(message = "{cv.id.not_blank}") String cvId
) {
}
