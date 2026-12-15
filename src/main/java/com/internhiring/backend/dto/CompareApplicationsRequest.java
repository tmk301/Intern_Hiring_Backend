package com.internhiring.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CompareApplicationsRequest(
        @NotNull @Size(min = 2, max = 3, message = "Select between 2 and 3 applications to compare")
        List<Long> applicationIds
) {
}
