package com.internhiring.backend.service;

import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.MicroTaskSubmission;

public interface DefenseQuestionGenerator {

    GeneratedDefenseQuestion generate(JobMicroTask microTask, MicroTaskSubmission submission);

    record GeneratedDefenseQuestion(String question, DefenseSource source) {
    }
}
