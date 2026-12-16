package com.internhiring.backend.dto;

import java.util.List;

public record BlindCvStructuredData(
        String headlineRole,
        String summaryBlind,
        List<String> skills,
        List<BlindProjectItem> projects,
        List<BlindExperienceItem> experience,
        List<String> achievements,
        List<String> spokenLanguages
) {
    public record BlindProjectItem(
            String title,
            String role,
            String duration,
            List<String> techStack,
            List<String> highlights
    ) {
    }

    public record BlindExperienceItem(
            String role,
            String organizationDescriptor,
            String duration,
            List<String> highlights
    ) {
    }
}
