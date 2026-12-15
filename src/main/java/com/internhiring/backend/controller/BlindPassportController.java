package com.internhiring.backend.controller;

import com.internhiring.backend.dto.BlindCvFitCheckRequest;
import com.internhiring.backend.dto.BlindCvFitCheckResponse;
import com.internhiring.backend.dto.BlindCvResponse;
import com.internhiring.backend.dto.BlindPassportOverviewResponse;
import com.internhiring.backend.dto.GenerateBlindCvRequest;
import com.internhiring.backend.dto.StartVivaRequest;
import com.internhiring.backend.dto.SubmitVivaAnswerRequest;
import com.internhiring.backend.dto.VivaSessionResponse;
import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.service.BlindCvService;
import com.internhiring.backend.service.WorkAuthenticityService;
import com.internhiring.backend.util.Translator;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/candidates/blind-passport")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CANDIDATE')")
public class BlindPassportController {

    private final BlindCvService blindCvService;
    private final WorkAuthenticityService workAuthenticityService;

    @GetMapping
    public ResponseEntity<BlindPassportOverviewResponse> getOverview(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        BlindCvResponse activeBlindCv = blindCvService.getActiveBlindCv(principal.getId()).orElse(null);
        List<VivaSessionResponse> workProofs = workAuthenticityService.listCandidateProofs(principal.getId());
        return ResponseEntity.ok(new BlindPassportOverviewResponse(activeBlindCv, workProofs));
    }

    @PostMapping(value = "/blind-cv", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<BlindCvResponse> generateBlindCvFromJson(
            @Valid @RequestBody GenerateBlindCvRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(blindCvService.generateFromExistingCv(principal.getId(), request.cvId()));
    }

    @PostMapping(value = "/blind-cv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BlindCvResponse> generateBlindCvFromMultipart(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "cvId", required = false) String cvId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        if (file != null && !file.isEmpty()) {
            return ResponseEntity.ok(blindCvService.generateFromUploadedPdf(principal.getId(), file));
        }
        if (cvId != null && !cvId.isBlank()) {
            return ResponseEntity.ok(blindCvService.generateFromExistingCv(principal.getId(), cvId));
        }
        throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
    }

    @PostMapping("/fit-check")
    public ResponseEntity<BlindCvFitCheckResponse> analyzeJobFit(
            @Valid @RequestBody BlindCvFitCheckRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(blindCvService.analyzeJobFit(principal.getId(), request));
    }

    @PostMapping(value = "/viva/start", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<VivaSessionResponse> startVivaJson(
            @Valid @RequestBody StartVivaRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(workAuthenticityService.startViva(principal.getId(), request, null));
    }

    @PostMapping(value = "/viva/start", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VivaSessionResponse> startVivaMultipart(
            @RequestParam("artifactType") ArtifactType artifactType,
            @RequestParam(value = "githubUrl", required = false) String githubUrl,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "codeLanguage", required = false) String codeLanguage,
            @RequestParam(value = "techStack", required = false) List<String> techStack,
            @RequestParam(value = "content", required = false) String content,
            @RequestParam(value = "practiceMode", required = false, defaultValue = "false") boolean practiceMode,
            @RequestPart(value = "file", required = false) MultipartFile file,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        StartVivaRequest request = new StartVivaRequest(artifactType, githubUrl, title, codeLanguage, techStack, content, practiceMode);
        return ResponseEntity.ok(workAuthenticityService.startViva(principal.getId(), request, file));
    }

    @PostMapping("/viva/{proofId}/answer")
    public ResponseEntity<VivaSessionResponse> submitVivaAnswer(
            @PathVariable Long proofId,
            @Valid @RequestBody(required = false) SubmitVivaAnswerRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(workAuthenticityService.submitTurnAnswer(principal.getId(), proofId, request));
    }

    @DeleteMapping("/viva/{proofId}")
    public ResponseEntity<Void> deleteVivaProof(
            @PathVariable Long proofId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        workAuthenticityService.deleteProof(principal.getId(), proofId);
        return ResponseEntity.noContent().build();
    }
}
