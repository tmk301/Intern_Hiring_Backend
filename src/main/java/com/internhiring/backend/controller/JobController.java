package com.internhiring.backend.controller;

import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.dto.UpdateJobCoordinatesRequest;
import com.internhiring.backend.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    @GetMapping
    public List<JobResponse> getAllPublicJobs() {
        return jobService.getAvailableJobs();
    }

    @GetMapping("/featured")
    public List<JobResponse> getFeaturedJobs() {
        return jobService.getFeaturedJobs();
    }

    @GetMapping("/stats")
    public List<Map<String, Object>> getJobStatisticsByStatus() {
        return jobService.getJobStatisticsByStatus();
    }

    @GetMapping("/{id}")
    public JobResponse getJobDetail(@PathVariable Long id) {
        return jobService.getJobDetail(id);
    }

    @GetMapping("/{id}/management")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public JobResponse getManagedJobDetail(@PathVariable Long id) {
        return jobService.getManagedJobDetail(id);
    }

    @PutMapping("/{id}/coordinates")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public JobResponse updateCoordinates(
            @PathVariable Long id,
            @Valid @RequestBody UpdateJobCoordinatesRequest request) {
        return jobService.updateCoordinates(id, request.latitude(), request.longitude());
    }
}
