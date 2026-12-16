package com.internhiring.backend.dto;

import jakarta.validation.constraints.Size;

public record MicroTaskDefenseRequest(
        @Size(max = 5000, message = "Defense answer must not exceed 5000 characters") String defenseAnswer
) {
}
