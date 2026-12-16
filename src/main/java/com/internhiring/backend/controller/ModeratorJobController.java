package com.internhiring.backend.controller;

import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.entity.AuditAction;
import com.internhiring.backend.entity.AuditTargetType;
import com.internhiring.backend.service.AuditLogService;
import com.internhiring.backend.service.ModerationService;
import lombok.RequiredArgsConstructor;
import com.internhiring.backend.dto.UpdateJobHiddenRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/moderator/jobs")
@RequiredArgsConstructor
public class ModeratorJobController {

    private final ModerationService jobModerationService;
    private final AuditLogService auditLogService;

    @GetMapping
    public ResponseEntity<List<ModeratorJobResponse>> getAllJobs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return pagedResponse(jobModerationService.getAllJobs(
                PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100)))));
    }

    @GetMapping("/pending")
    public ResponseEntity<List<ModeratorJobResponse>> getPendingJobs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return pagedResponse(jobModerationService.getPendingJobs(
                PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, 100)))));
    }

    private ResponseEntity<List<ModeratorJobResponse>> pagedResponse(Page<ModeratorJobResponse> page) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(page.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(page.getTotalPages()))
                .header("X-Page", String.valueOf(page.getNumber()))
                .header("X-Page-Size", String.valueOf(page.getSize()))
                .body(page.getContent());
    }

    @GetMapping("/{jobId}")
    public ModeratorJobResponse getJobDetail(@PathVariable Long jobId) {
        return jobModerationService.getJobDetail(jobId);
    }

    @PatchMapping("/{jobId}/approve")
    public ModeratorJobResponse approveJob(@PathVariable Long jobId) {
        ModeratorJobResponse response = jobModerationService.approveJob(jobId);
        auditLogService.record(
                AuditAction.JOB_APPROVED,
                AuditTargetType.JOB,
                jobId,
                "Approved job " + response.title(),
                Map.of("title", response.title()));
        return response;
    }

    @PatchMapping("/{jobId}/reject")
    public ModeratorJobResponse rejectJob(@PathVariable Long jobId) {
        ModeratorJobResponse response = jobModerationService.rejectJob(jobId);
        auditLogService.record(
                AuditAction.JOB_REJECTED,
                AuditTargetType.JOB,
                jobId,
                "Rejected job " + response.title(),
                Map.of("title", response.title()));
        return response;
    }

    @PatchMapping("/{jobId}/hidden")
    public ModeratorJobResponse toggleJobHidden(
            @PathVariable Long jobId,
            @Valid @RequestBody UpdateJobHiddenRequest request) {
        ModeratorJobResponse response = jobModerationService.toggleJobHidden(jobId, request.hidden());
        auditLogService.record(
                AuditAction.ADMIN_JOB_UPDATED,
                AuditTargetType.JOB,
                jobId,
                (request.hidden() ? "Hidden" : "Unhidden") + " job " + response.title(),
                Map.of("title", response.title(), "hidden", String.valueOf(request.hidden())));
        return response;
    }

    @PatchMapping("/{jobId}/trash")
    public ModeratorJobResponse trashJob(@PathVariable Long jobId) {
        ModeratorJobResponse response = jobModerationService.trashJob(jobId);
        auditLogService.record(
                AuditAction.ADMIN_JOB_TRASHED,
                AuditTargetType.JOB,
                jobId,
                "Moved job to trash " + response.title(),
                Map.of("title", response.title()));
        return response;
    }

    @PatchMapping("/{jobId}/restore")
    public ModeratorJobResponse restoreJob(@PathVariable Long jobId) {
        ModeratorJobResponse response = jobModerationService.restoreJob(jobId);
        auditLogService.record(
                AuditAction.ADMIN_JOB_RESTORED,
                AuditTargetType.JOB,
                jobId,
                "Restored job " + response.title(),
                Map.of("title", response.title()));
        return response;
    }

    @DeleteMapping("/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteJobPermanently(@PathVariable Long jobId) {
        jobModerationService.deleteJobPermanently(jobId);
        auditLogService.record(
                AuditAction.ADMIN_JOB_DELETED,
                AuditTargetType.JOB,
                jobId,
                "Permanently deleted job " + jobId,
                Map.of("jobId", String.valueOf(jobId)));
    }
}
