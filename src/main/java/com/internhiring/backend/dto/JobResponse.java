package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.JobStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record JobResponse(
        Long id,
        String title,
        String company,
        String employerName,
        String employerEmail,
        String location,
        String type,
        String salary,
        String currency,
        String mode,
        String experience,
        String description,
        Double latitude,
        Double longitude,
        LocalDate applicationDeadline,
        JobStatus status,
        boolean hidden,
        Long recruiterId,
        long viewCount,
        long favoriteCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime deletedAt,
        int slaDays,
        boolean blindModeEnabled,
        SlaMetricsResponse slaMetrics,
        MicroTaskOverviewResponse microTask,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags
) {
    public JobResponse(
            Long id,
            String title,
            String company,
            String employerName,
            String employerEmail,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            String description,
            Double latitude,
            Double longitude,
            LocalDate applicationDeadline,
            JobStatus status,
            boolean hidden,
            Long recruiterId,
            long viewCount,
            long favoriteCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                recruiterId, viewCount, favoriteCount, createdAt, updatedAt, deletedAt,
                7, false, null, null, BlindScreeningMode.STANDARD_CV, List.of());
    }

    public JobResponse(
            Long id,
            String title,
            String company,
            String employerName,
            String employerEmail,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            String description,
            Double latitude,
            Double longitude,
            LocalDate applicationDeadline,
            JobStatus status,
            boolean hidden,
            Long recruiterId,
            long viewCount,
            long favoriteCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            int slaDays,
            boolean blindModeEnabled,
            SlaMetricsResponse slaMetrics
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                recruiterId, viewCount, favoriteCount, createdAt, updatedAt, deletedAt,
                slaDays, blindModeEnabled, slaMetrics, null,
                blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV, List.of());
    }

    public JobResponse(
            Long id,
            String title,
            String company,
            String employerName,
            String employerEmail,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            String description,
            Double latitude,
            Double longitude,
            LocalDate applicationDeadline,
            JobStatus status,
            boolean hidden,
            Long recruiterId,
            long viewCount,
            long favoriteCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            int slaDays,
            boolean blindModeEnabled,
            SlaMetricsResponse slaMetrics,
            MicroTaskOverviewResponse microTask
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                recruiterId, viewCount, favoriteCount, createdAt, updatedAt, deletedAt,
                slaDays, blindModeEnabled, slaMetrics, microTask,
                blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV, List.of());
    }
}
