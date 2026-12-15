package com.internhiring.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobMicroTask;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record RecruiterJobResponse(
        Long id,
        String title,
        String company,
        @JsonProperty("employer_name") String employerName,
        @JsonProperty("employer_email") String employerEmail,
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
        String status,
        boolean hidden,
        @JsonProperty("created_at") LocalDateTime createdAt,
        @JsonProperty("updated_at") LocalDateTime updatedAt,
        @JsonProperty("deleted_at") LocalDateTime deletedAt,
        int slaDays,
        boolean blindModeEnabled,
        MicroTaskResponse microTask,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags
) {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    public RecruiterJobResponse(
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
            String status,
            boolean hidden,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                createdAt, updatedAt, deletedAt, 7, false, null, BlindScreeningMode.STANDARD_CV, List.of());
    }

    public RecruiterJobResponse(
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
            String status,
            boolean hidden,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            int slaDays,
            boolean blindModeEnabled
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                createdAt, updatedAt, deletedAt, slaDays, blindModeEnabled, null,
                blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV, List.of());
    }

    public RecruiterJobResponse(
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
            String status,
            boolean hidden,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            LocalDateTime deletedAt,
            int slaDays,
            boolean blindModeEnabled,
            MicroTaskResponse microTask
    ) {
        this(id, title, company, employerName, employerEmail, location, type, salary, currency, mode,
                experience, description, latitude, longitude, applicationDeadline, status, hidden,
                createdAt, updatedAt, deletedAt, slaDays, blindModeEnabled, microTask,
                blindModeEnabled ? BlindScreeningMode.MICRO_TASK : BlindScreeningMode.STANDARD_CV, List.of());
    }

    public static RecruiterJobResponse from(Job job) {
        return from(job, null);
    }

    public static RecruiterJobResponse from(Job job, JobMicroTask microTask) {
        return new RecruiterJobResponse(
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                job.getEmployerName(),
                job.getEmployerEmail(),
                job.getLocation(),
                job.getType(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getExperience(),
                job.getDescription(),
                job.getLatitude(),
                job.getLongitude(),
                job.getApplicationDeadline(),
                job.getStatus() == null ? null : job.getStatus().name(),
                job.isHidden(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                job.getDeletedAt(),
                job.getSlaDays(),
                job.isBlindModeEnabled(),
                MicroTaskResponse.from(microTask),
                job.resolveEffectiveBlindScreeningMode(),
                parseFocusTags(job.getEvaluationFocusTags())
        );
    }

    public static List<String> parseFocusTags(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = OBJECT_MAPPER.readValue(rawJson, STRING_LIST_TYPE);
            return parsed == null ? List.of() : parsed.stream().filter(s -> s != null && !s.isBlank()).toList();
        } catch (Exception ignored) {
            return List.of();
        }
    }
}
