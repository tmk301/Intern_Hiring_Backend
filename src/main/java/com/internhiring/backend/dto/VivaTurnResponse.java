package com.internhiring.backend.dto;

import com.internhiring.backend.entity.VivaFocusDimension;
import com.internhiring.backend.entity.VivaQuestionSource;

import java.time.LocalDateTime;

public record VivaTurnResponse(
        int turnNumber,
        VivaFocusDimension focusDimension,
        String questionText,
        VivaQuestionSource questionSource,
        String answerText,
        LocalDateTime startedAt,
        LocalDateTime deadlineAt,
        LocalDateTime answeredAt,
        long remainingSeconds,
        Long firstKeyLatencyMs,
        int pasteChars,
        int tabSwitches,
        int fullscreenExits,
        Double monotonicTypingRatio,
        Integer turnScore,
        String aiObservation,
        String referencePath,
        String referenceExcerpt
) {
    public VivaTurnResponse(
            int turnNumber,
            VivaFocusDimension focusDimension,
            String questionText,
            VivaQuestionSource questionSource,
            String answerText,
            LocalDateTime startedAt,
            LocalDateTime deadlineAt,
            LocalDateTime answeredAt,
            long remainingSeconds,
            Long firstKeyLatencyMs,
            int pasteChars,
            int tabSwitches,
            int fullscreenExits,
            Double monotonicTypingRatio,
            Integer turnScore,
            String aiObservation
    ) {
        this(turnNumber, focusDimension, questionText, questionSource, answerText, startedAt,
                deadlineAt, answeredAt, remainingSeconds, firstKeyLatencyMs, pasteChars,
                tabSwitches, fullscreenExits, monotonicTypingRatio, turnScore, aiObservation,
                null, null);
    }
}
