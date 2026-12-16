package com.internhiring.backend.dto;

import java.util.List;

public record RedactedCategoryStat(
        String category,
        int count,
        List<String> maskedExamples
) {
}
