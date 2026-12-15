package com.internhiring.backend.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.RecruiterStudioOverviewResponse;
import com.internhiring.backend.dto.StudioTemplateRequest;
import com.internhiring.backend.dto.StudioTemplateResponse;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.RecruiterStudioTemplate;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.AiStudioUsageLogRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.RecruiterStudioTemplateRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.service.HiringStudioAiService;
import com.internhiring.backend.service.RecruiterJobService;
import com.internhiring.backend.util.Translator;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/recruiter/studio")
@RequiredArgsConstructor
@PreAuthorize("hasRole('RECRUITER')")
public class RecruiterStudioController {

    private static final int MAX_TEMPLATES_PER_RECRUITER = 20;
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final AiStudioUsageLogRepository usageLogRepository;
    private final RecruiterStudioTemplateRepository templateRepository;
    private final ObjectMapper objectMapper;

    @GetMapping("/overview")
    @Transactional(readOnly = true)
    public RecruiterStudioOverviewResponse getOverview(@AuthenticationPrincipal AuthenticatedUser principal) {
        User recruiter = currentUser(principal);
        boolean partner = recruiter.hasActiveMembership();
        long activeVisibleJobs = jobRepository.countByRecruiterIdAndHiddenFalseAndDeletedAtIsNull(recruiter.getId());
        long aiDraftsUsed30d = usageLogRepository.countByUserIdAndActionTypeAndCreatedAtAfter(
                recruiter.getId(), HiringStudioAiService.ACTION_AI_JOB_DRAFT, LocalDateTime.now().minusDays(30));

        List<StudioTemplateResponse> templates = partner
                ? templateRepository.findByUserIdOrderByCreatedAtDesc(recruiter.getId()).stream()
                        .map(this::toResponse)
                        .toList()
                : List.of();

        return new RecruiterStudioOverviewResponse(
                partner,
                activeVisibleJobs,
                partner ? null : RecruiterJobService.FREE_ACTIVE_VISIBLE_JOB_LIMIT,
                aiDraftsUsed30d,
                partner ? null : HiringStudioAiService.FREE_AI_DRAFTS_PER_30_DAYS,
                templates
        );
    }

    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public StudioTemplateResponse createTemplate(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody StudioTemplateRequest request) {
        User recruiter = currentUser(principal);
        if (!recruiter.hasActiveMembership()) {
            throw new AccessDeniedException(Translator.toLocale("error.partner_feature_only"));
        }
        if (templateRepository.countByUserId(recruiter.getId()) >= MAX_TEMPLATES_PER_RECRUITER) {
            throw new IllegalArgumentException("Maximum of " + MAX_TEMPLATES_PER_RECRUITER + " saved templates reached");
        }
        BlindScreeningMode mode = request.blindScreeningMode() != null
                ? request.blindScreeningMode()
                : BlindScreeningMode.BLIND_CV_WITH_VIVA;
        if (mode == BlindScreeningMode.STANDARD_CV) {
            throw new IllegalArgumentException(Translator.toLocale("error.blind_mode_mandatory"));
        }
        int slaDays = request.slaDays() != null ? request.slaDays() : 5;
        if (slaDays < 3 || slaDays > 14) {
            throw new IllegalArgumentException(Translator.toLocale("error.invalid_sla_days"));
        }

        List<String> normalizedTags = request.evaluationFocusTags() == null ? List.of()
                : request.evaluationFocusTags().stream()
                        .filter(t -> t != null && !t.isBlank())
                        .map(t -> t.trim().length() > 60 ? t.trim().substring(0, 60) : t.trim())
                        .distinct()
                        .limit(8)
                        .toList();

        RecruiterStudioTemplate entity = new RecruiterStudioTemplate();
        entity.setUser(recruiter);
        entity.setTemplateName(request.templateName().trim());
        entity.setJobType(trimToNull(request.jobType()));
        entity.setWorkMode(trimToNull(request.workMode()));
        entity.setBlindScreeningMode(mode);
        entity.setSlaDays(slaDays);
        entity.setEvaluationFocusTagsJson(writeJson(normalizedTags));
        entity.setDescriptionMarkdown(trimToNull(request.descriptionMarkdown()));

        return toResponse(templateRepository.save(entity));
    }

    @DeleteMapping("/templates/{templateId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteTemplate(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long templateId) {
        RecruiterStudioTemplate tpl = templateRepository.findByIdAndUserId(templateId, principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Template not found"));
        templateRepository.delete(tpl);
    }

    private StudioTemplateResponse toResponse(RecruiterStudioTemplate tpl) {
        return new StudioTemplateResponse(
                tpl.getId(),
                tpl.getTemplateName(),
                tpl.getJobType(),
                tpl.getWorkMode(),
                tpl.getBlindScreeningMode(),
                tpl.getSlaDays(),
                readStringList(tpl.getEvaluationFocusTagsJson()),
                tpl.getDescriptionMarkdown(),
                tpl.getCreatedAt()
        );
    }

    private String writeJson(List<String> tags) {
        if (tags == null || tags.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(tags);
        } catch (Exception ex) {
            return null;
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<String> parsed = objectMapper.readValue(json, STRING_LIST_TYPE);
            return parsed == null ? List.of() : parsed;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private User currentUser(AuthenticatedUser principal) {
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new IllegalArgumentException("Authenticated user not found"));
    }
}
