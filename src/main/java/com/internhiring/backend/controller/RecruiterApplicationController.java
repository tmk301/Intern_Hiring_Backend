package com.internhiring.backend.controller;

import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.dto.RecruiterApplicationResponse;
import com.internhiring.backend.dto.RecruiterApplicationReviewRequest;
import com.internhiring.backend.dto.RecruiterFormFieldRequest;
import com.internhiring.backend.dto.RecruiterFormFieldResponse;
import com.internhiring.backend.entity.RecruiterApplicationStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.service.RecruiterApplicationService;
import com.internhiring.backend.service.RecruiterFormFieldService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/recruiter")
@RequiredArgsConstructor
public class RecruiterApplicationController {

    private final RecruiterFormFieldService fieldService;
    private final RecruiterApplicationService applicationService;
    private final UserRepository userRepository;

    @GetMapping("/form-fields")
    public ResponseEntity<List<RecruiterFormFieldResponse>> getFields(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ResponseEntity.ok(fieldService.getFields(includeInactive));
    }

    @PostMapping("/form-fields")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RecruiterFormFieldResponse> createField(@Valid @RequestBody RecruiterFormFieldRequest request) {
        return ResponseEntity.ok(fieldService.create(request));
    }

    @PutMapping("/form-fields/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RecruiterFormFieldResponse> updateField(
            @PathVariable Long id,
            @Valid @RequestBody RecruiterFormFieldRequest request) {
        return ResponseEntity.ok(fieldService.update(id, request));
    }

    @DeleteMapping("/form-fields/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteField(@PathVariable Long id) {
        fieldService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/applications")
    @PreAuthorize("hasAnyRole('CANDIDATE','RECRUITER','ADMIN')")
    public ResponseEntity<RecruiterApplicationResponse> submit(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody RecruiterApplicationRequest request) {
        return ResponseEntity.ok(applicationService.submit(currentUser(principal), request));
    }

    @GetMapping("/applications")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<RecruiterApplicationResponse>> list(
            @RequestParam(required = false) RecruiterApplicationStatus status) {
        return ResponseEntity.ok(applicationService.getApplications(status));
    }

    @PostMapping("/applications/{id}/review")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RecruiterApplicationResponse> review(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody RecruiterApplicationReviewRequest request) {
        return ResponseEntity.ok(applicationService.review(id, currentUser(principal), request));
    }

    private User currentUser(AuthenticatedUser principal) {
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new IllegalArgumentException("Authenticated user not found"));
    }
}
