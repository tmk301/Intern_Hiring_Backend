package com.internhiring.backend.controller;

import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.service.JobModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/moderator/jobs")
@RequiredArgsConstructor
public class ModeratorJobController {

    private final JobModerationService jobModerationService;

    @GetMapping("/pending")
    public List<ModeratorJobResponse> getPendingJobs() {
        return jobModerationService.getPendingJobs();
    }

    @GetMapping("/{jobId}")
    public ModeratorJobResponse getJobDetail(@PathVariable Long jobId) {
        return jobModerationService.getJobDetail(jobId);
    }

    @PatchMapping("/{jobId}/approve")
    public ModeratorJobResponse approveJob(@PathVariable Long jobId) {
        return jobModerationService.approveJob(jobId);
    }

    @PatchMapping("/{jobId}/reject")
    public ModeratorJobResponse rejectJob(@PathVariable Long jobId) {
        return jobModerationService.rejectJob(jobId);
    }
}
