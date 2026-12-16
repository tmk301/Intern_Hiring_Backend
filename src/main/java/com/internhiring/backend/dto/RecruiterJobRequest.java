package com.internhiring.backend.dto;

import com.internhiring.backend.entity.BlindScreeningMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;
import java.util.List;

public record RecruiterJobRequest(
        @NotBlank(message = "Title is required") String title,
        String company,
        String employerName,
        String location,
        @NotBlank(message = "Type is required") String type,
        String salary,
        String currency,
        String mode,
        String experience,
        @FutureOrPresent(message = "Application deadline must be today or in the future") LocalDate applicationDeadline,
        @NotBlank(message = "Description is required") String description,
        @Min(value = 3, message = "SLA days must be between 3 and 14") @Max(value = 14, message = "SLA days must be between 3 and 14") Integer slaDays,
        Boolean blindModeEnabled,
        @Valid MicroTaskRequest microTask,
        BlindScreeningMode blindScreeningMode,
        List<String> evaluationFocusTags
) {
    public RecruiterJobRequest(
            String title,
            String company,
            String employerName,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            LocalDate applicationDeadline,
            String description
    ) {
        this(title, company, employerName, location, type, salary, currency, mode, experience,
                applicationDeadline, description, null, null, null, null, null);
    }

    public RecruiterJobRequest(
            String title,
            String company,
            String employerName,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            LocalDate applicationDeadline,
            String description,
            Integer slaDays,
            Boolean blindModeEnabled
    ) {
        this(title, company, employerName, location, type, salary, currency, mode, experience,
                applicationDeadline, description, slaDays, blindModeEnabled, null, null, null);
    }

    public RecruiterJobRequest(
            String title,
            String company,
            String employerName,
            String location,
            String type,
            String salary,
            String currency,
            String mode,
            String experience,
            LocalDate applicationDeadline,
            String description,
            Integer slaDays,
            Boolean blindModeEnabled,
            MicroTaskRequest microTask
    ) {
        this(title, company, employerName, location, type, salary, currency, mode, experience,
                applicationDeadline, description, slaDays, blindModeEnabled, microTask, null, null);
    }
}
