package com.internhiring.backend.dto;

import java.time.LocalDateTime;

public record MicroTaskSnapshotResponse(
        Long applicationId,
        int seqNo,
        boolean duplicateIgnored,
        LocalDateTime savedAt,
        long remainingSeconds,
        int totalPasteEvents,
        int maxPasteChars,
        int totalTabSwitches
) {
}
