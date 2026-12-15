package com.internhiring.backend.dto;

import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskFormat;

public record MicroTaskResponse(
        Long id,
        String title,
        String prompt,
        MicroTaskFormat taskFormat,
        String codeLanguage,
        String starterCode,
        int durationMinutes,
        String fallbackDefenseQuestion,
        String evaluationRubric
) {
    public static MicroTaskResponse from(JobMicroTask task) {
        if (task == null) {
            return null;
        }
        return new MicroTaskResponse(
                task.getId(),
                task.getTitle(),
                task.getPrompt(),
                task.getTaskFormat(),
                task.getCodeLanguage(),
                task.getStarterCode(),
                task.getDurationMinutes(),
                task.getFallbackDefenseQuestion(),
                task.getEvaluationRubric()
        );
    }
}
