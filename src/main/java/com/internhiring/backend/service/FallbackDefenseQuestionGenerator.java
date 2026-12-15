package com.internhiring.backend.service;

import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskSubmission;
import org.springframework.stereotype.Component;

@Component
public class FallbackDefenseQuestionGenerator implements DefenseQuestionGenerator {

    @Override
    public GeneratedDefenseQuestion generate(JobMicroTask microTask, MicroTaskSubmission submission) {
        String question = microTask != null ? microTask.getFallbackDefenseQuestion() : null;
        return new GeneratedDefenseQuestion(question, DefenseSource.RECRUITER_FALLBACK);
    }
}
