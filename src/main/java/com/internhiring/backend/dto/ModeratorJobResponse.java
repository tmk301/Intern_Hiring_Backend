package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;

import java.time.LocalDateTime;
import java.util.List;

public record ModeratorJobResponse(
        Long id,
        String title,
        String description,
        String company,
        String location,
        String salary,
        String currency,
        String mode,
        String type,
        String experience,
        Double latitude,
        Double longitude,
        String status,
        boolean hidden,
        Long recruiterId,
        String recruiterName,
        String employerName,
        String employerEmail,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime deletedAt,
        int slaDays,
        boolean blindModeEnabled,
        MicroTaskResponse microTask,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags
) {
    public ModeratorJobResponse(
            Long id,
            String title,
            String description,
            String company,
            String location,
            String salary,
            String currency,
            String mode,
            String type,
            String experience,
            Double latitude,
            Double longitude,
            String status,
            boolean hidden,
            Long recruiterId,
            String recruiterName,
            String employerName,
            String employerEmail,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt
    ) {
        this(id, title, description, company, location, salary, currency, mode, type, experience,
                latitude, longitude, status, hidden, recruiterId, recruiterName, employerName,
                employerEmail, createdAt, updatedAt, deletedAt, 7, false, null,
                BlindScreeningMode.STANDARD_CV, List.of());
    }

    public ModeratorJobResponse(
            Long id,
            String title,
            String description,
            String company,
            String location,
            String salary,
            String currency,
            String mode,
            String type,
            String experience,
            Double latitude,
            Double longitude,
            String status,
            boolean hidden,
            Long recruiterId,
            String recruiterName,
            String employerName,
            String employerEmail,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            int slaDays,
            boolean blindModeEnabled,
            MicroTaskResponse microTask
    ) {
        this(id, title, description, company, location, salary, currency, mode, type, experience,
                latitude, longitude, status, hidden, recruiterId, recruiterName, employerName,
                employerEmail, createdAt, updatedAt, deletedAt, slaDays, blindModeEnabled, microTask,
                blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV, List.of());
    }
}
