package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindCvExtractionSource;

import java.time.LocalDateTime;
import java.util.List;

public record BlindCvResponse(
        Long id,
        String sourceCvId,
        String sourceFileName,
        String headlineRole,
        String summaryBlind,
        List<String> skills,
        List<BlindCvStructuredData.BlindProjectItem> projects,
        List<BlindCvStructuredData.BlindExperienceItem> experience,
        List<String> achievements,
        List<String> spokenLanguages,
        List<RedactedCategoryStat> redactedItems,
        int redactedCount,
        BlindCvExtractionSource extractionSource,
        boolean active,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    /** Zero-Leak view for Recruiter Round-1 dossier: strips source file metadata and raw redacted examples. */
    public BlindCvResponse toRecruiterBlindView() {
        return new BlindCvResponse(
                id,
                null,
                null,
                headlineRole,
                summaryBlind,
                skills,
                projects,
                experience,
                achievements,
                spokenLanguages,
                List.of(),
                redactedCount,
                extractionSource,
                active,
                createdAt,
                updatedAt
        );
    }
}
