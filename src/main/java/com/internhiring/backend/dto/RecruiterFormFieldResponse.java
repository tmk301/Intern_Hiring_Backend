package com.internhiring.backend.dto;

import com.internhiring.backend.entity.RecruiterFormFieldType;

public record RecruiterFormFieldResponse(
        Long id,
        String name,
        String label,
        RecruiterFormFieldType type,
        String placeholder,
        boolean required,
        int sortOrder,
        boolean active) {
}
