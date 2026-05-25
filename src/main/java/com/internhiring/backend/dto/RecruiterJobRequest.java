package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record RecruiterJobRequest(
        @NotBlank(message = "Title is required") String title,
        @NotBlank(message = "Company is required") String company,
        String employerName,
        String location,
        @NotBlank(message = "Type is required") String type,
        String salary,
        @NotBlank(message = "Description is required") String description
) {
}
