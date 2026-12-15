package com.internhiring.backend.controller;

import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.util.Translator;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.dto.MicroTaskDefenseRequest;
import com.internhiring.backend.dto.MicroTaskDefenseResponse;
import com.internhiring.backend.dto.MicroTaskSessionResponse;
import com.internhiring.backend.dto.MicroTaskSnapshotRequest;
import com.internhiring.backend.dto.MicroTaskSnapshotResponse;
import com.internhiring.backend.dto.MicroTaskSubmitRequest;
import com.internhiring.backend.dto.MicroTaskSubmitResponse;
import com.internhiring.backend.service.JobFavoriteService;
import com.internhiring.backend.service.JobApplicationService;
import com.internhiring.backend.service.MicroTaskService;
import com.internhiring.backend.security.AuthenticatedUser; // Đổi lại import này cho khớp với class bảo mật dự án của bạn
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/candidates")
@RequiredArgsConstructor
public class CandidateJobController {

    private final JobApplicationService applicationService;
    private final JobFavoriteService favoriteService;
    private final MicroTaskService microTaskService;

    @GetMapping("/applications")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<List<CandidateApplicationResponse>> getMyApplications(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(applicationService.getMyApplications(principal.getId(), status));
    }

    @PostMapping("/jobs/{jobId}/apply")
    @PreAuthorize("hasRole('CANDIDATE')") // Chỉ ứng viên mới được nộp đơn
    public ResponseEntity<?> applyJob(
            @PathVariable Long jobId,
            @Valid @RequestBody(required = false) ApplyJobRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) { // Sử dụng class chứa thông tin User đăng nhập của bạn

        try {
            applicationService.applyForJob(jobId, principal.getId(), request != null ? request : new ApplyJobRequest());
            return ResponseEntity.ok(Map.of("message", Translator.toLocale("api.success.apply")));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @GetMapping("/favorites")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<List<JobResponse>> getMyFavorites(@AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(favoriteService.getMyFavorites(principal.getId()));
    }

    @PostMapping("/jobs/{jobId}/favorite")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<JobResponse> addFavorite(
            @PathVariable Long jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(favoriteService.addFavorite(jobId, principal.getId()));
    }

    @DeleteMapping("/jobs/{jobId}/favorite")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<JobResponse> removeFavorite(
            @PathVariable Long jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(favoriteService.removeFavorite(jobId, principal.getId()));
    }

    @PostMapping("/jobs/{jobId}/micro-task/start")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<MicroTaskSessionResponse> startMicroTask(
            @PathVariable Long jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(microTaskService.startSession(jobId, principal.getId()));
    }

    @PostMapping("/jobs/{jobId}/micro-task/snapshots")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<MicroTaskSnapshotResponse> saveMicroTaskSnapshot(
            @PathVariable Long jobId,
            @Valid @RequestBody MicroTaskSnapshotRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(microTaskService.saveSnapshot(jobId, principal.getId(), request));
    }

    @PostMapping("/jobs/{jobId}/micro-task/submit")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<MicroTaskSubmitResponse> submitMicroTask(
            @PathVariable Long jobId,
            @Valid @RequestBody(required = false) MicroTaskSubmitRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(microTaskService.submitTask(jobId, principal.getId(), request));
    }

    @PostMapping("/jobs/{jobId}/micro-task/defense")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<MicroTaskDefenseResponse> submitMicroTaskDefense(
            @PathVariable Long jobId,
            @Valid @RequestBody(required = false) MicroTaskDefenseRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(microTaskService.submitDefense(jobId, principal.getId(), request));
    }

    @DeleteMapping("/jobs/{jobId}/test-reset")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<Void> resetApplicationForTest(
            @PathVariable Long jobId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        microTaskService.resetCandidateJobApplicationForTest(jobId, principal.getId());
        return ResponseEntity.noContent().build();
    }
}
