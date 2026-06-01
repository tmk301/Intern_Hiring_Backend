package com.internhiring.backend.controller;

import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.dto.UpdateJobStatusRequest;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.service.RecruiterJobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/recruiter/jobs")
@RequiredArgsConstructor
public class RecruiterJobController {

    private final RecruiterJobService jobService;
    private final UserRepository userRepository;

    @GetMapping
    @PreAuthorize("hasRole('RECRUITER')")
    public ResponseEntity<List<RecruiterJobResponse>> listJobs(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(jobService.listJobs(currentUser(principal)));
    }

    @PostMapping
    @PreAuthorize("hasRole('RECRUITER')")
    public ResponseEntity<RecruiterJobResponse> createJob(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody RecruiterJobRequest request) {
        return ResponseEntity.ok(jobService.createJob(currentUser(principal), request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('RECRUITER')")
    public ResponseEntity<RecruiterJobResponse> updateJobStatus(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateJobStatusRequest request) {
        return ResponseEntity.ok(jobService.updateJobStatus(id, currentUser(principal), request.getStatus()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('RECRUITER')")
    public ResponseEntity<Void> deleteJob(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        jobService.deleteJob(id, currentUser(principal));
        return ResponseEntity.noContent().build();
    }

    private User currentUser(AuthenticatedUser principal) {
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new IllegalArgumentException("Authenticated user not found"));
    }
}