package com.internhiring.backend.dto;

import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskFormat;

public record MicroTaskOverviewResponse(
        String title,
        MicroTaskFormat taskFormat,
        String codeLanguage,
        int durationMinutes
) {
    public static MicroTaskOverviewResponse from(JobMicroTask task) {
        if (task == null) {
            return null;
        }
        return new MicroTaskOverviewResponse(
                task.getTitle(),
                task.getTaskFormat(),
                task.getCodeLanguage(),
                task.getDurationMinutes()
        );
    }
}
