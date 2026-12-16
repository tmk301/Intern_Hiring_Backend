package com.internhiring.backend.controller;

import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.dto.UpdateJobCoordinatesRequest;
import com.internhiring.backend.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    @GetMapping
    public ResponseEntity<List<JobResponse>> getAllPublicJobs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return pagedResponse(jobService.getAvailableJobs(
                PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100)))));
    }

    @GetMapping("/featured")
    public ResponseEntity<List<JobResponse>> getFeaturedJobs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return pagedResponse(jobService.getFeaturedJobs(
                PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100)))));
    }

    private ResponseEntity<List<JobResponse>> pagedResponse(Page<JobResponse> page) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(page.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(page.getTotalPages()))
                .header("X-Page", String.valueOf(page.getNumber()))
                .header("X-Page-Size", String.valueOf(page.getSize()))
                .body(page.getContent());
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
