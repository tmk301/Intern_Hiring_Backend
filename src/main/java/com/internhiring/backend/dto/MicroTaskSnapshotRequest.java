package com.internhiring.backend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MicroTaskSnapshotRequest(
        @NotNull(message = "Sequence number is required") @Min(1) Integer seqNo,
        @Size(max = 100000) String content,
        @Min(0) Integer pasteEventsDelta,
        @Min(0) Integer maxPasteCharsDelta,
        @Min(0) Integer tabSwitchesDelta
) {
}
