package com.internhiring.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record SubmitVivaAnswerRequest(
        @Size(max = 3500) String answerText,
        @Min(0) Long firstKeyLatencyMs,
        @Min(0) Integer pasteChars,
        @Min(0) Integer pasteEvents,
        @Min(0) Integer tabSwitches,
        @Min(0) Integer fullscreenExits,
        @Min(0) @Max(1) Double monotonicTypingRatio,
        Boolean ignoreTelemetryPenalties
) {
    public SubmitVivaAnswerRequest(
            String answerText,
            Long firstKeyLatencyMs,
            Integer pasteChars,
            Integer pasteEvents,
            Integer tabSwitches,
            Integer fullscreenExits,
            Double monotonicTypingRatio) {
        this(answerText, firstKeyLatencyMs, pasteChars, pasteEvents, tabSwitches, fullscreenExits,
                monotonicTypingRatio, null);
    }
}
