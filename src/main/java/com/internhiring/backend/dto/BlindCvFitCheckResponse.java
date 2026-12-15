package com.internhiring.backend.dto;

import java.util.List;

public record BlindCvFitCheckResponse(
        Long jobId,
        int matchScore,
        List<String> matchedAreas,
        List<String> missingAreas,
        List<String> suggestions,
        String analysisSource
) {
}
