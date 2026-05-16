package com.internhiring.backend.dto;

import com.internhiring.backend.entity.RecruiterFormFieldType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record RecruiterFormFieldRequest(
        @NotBlank @Pattern(regexp = "^[a-zA-Z][a-zA-Z0-9_]*$") String name,
        @NotBlank String label,
        @NotNull RecruiterFormFieldType type,
        String placeholder,
        boolean required,
        int sortOrder,
        boolean active) {
}
