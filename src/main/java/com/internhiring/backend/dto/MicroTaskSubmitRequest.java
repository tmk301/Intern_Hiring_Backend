package com.internhiring.backend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record MicroTaskSubmitRequest(
        @Size(max = 100000) String finalContent,
        @Min(0) Integer pasteEventsDelta,
        @Min(0) Integer maxPasteCharsDelta,
        @Min(0) Integer tabSwitchesDelta,
        Boolean ignoreTelemetryPenalties
) {
    public MicroTaskSubmitRequest(
            String finalContent,
            Integer pasteEventsDelta,
            Integer maxPasteCharsDelta,
            Integer tabSwitchesDelta) {
        this(finalContent, pasteEventsDelta, maxPasteCharsDelta, tabSwitchesDelta, null);
    }
}
