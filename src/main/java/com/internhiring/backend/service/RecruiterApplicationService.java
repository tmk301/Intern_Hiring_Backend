package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.dto.RecruiterApplicationResponse;
import com.internhiring.backend.dto.RecruiterApplicationReviewRequest;
import com.internhiring.backend.entity.RecruiterApplication;
import com.internhiring.backend.entity.RecruiterApplicationStatus;
import com.internhiring.backend.entity.RecruiterFormField;
import com.internhiring.backend.entity.RecruiterFormFieldType;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RecruiterApplicationService {

    private final RecruiterApplicationRepository repository;
    private final RecruiterFormFieldService fieldService;
    private final UserRepository userRepository;

    public List<RecruiterApplicationResponse> getApplications(RecruiterApplicationStatus status) {
        List<RecruiterApplication> applications = status == null
                ? repository.findAllByOrderByCreatedAtDesc()
                : repository.findByStatusOrderByCreatedAtDesc(status);
        return applications.stream().map(this::toResponse).toList();
    }

    @Transactional
    public RecruiterApplicationResponse submit(User applicant, RecruiterApplicationRequest request) {
        repository.findFirstByApplicantAndStatusOrderByCreatedAtDesc(applicant, RecruiterApplicationStatus.PENDING)
                .ifPresent(existing -> {
                    throw new IllegalStateException("You already have a pending recruiter application");
                });

        List<RecruiterFormField> fields = fieldService.getActiveEntities();
        Map<String, String> sanitized = validateAndSanitize(fields, request.formData());

        RecruiterApplication application = new RecruiterApplication();
        application.setApplicant(applicant);
        application.setFormData(sanitized);
        application.setStatus(RecruiterApplicationStatus.PENDING);
        return toResponse(repository.save(application));
    }

    @Transactional
    public RecruiterApplicationResponse review(Long id, User reviewer, RecruiterApplicationReviewRequest request) {
        RecruiterApplication application = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Recruiter application not found: " + id));

        application.setStatus(Boolean.TRUE.equals(request.approved())
                ? RecruiterApplicationStatus.APPROVED
                : RecruiterApplicationStatus.REJECTED);
        // application.setReviewNote(request.reviewNote());
        // application.setReviewedBy(reviewer);
        // application.setReviewedAt(LocalDateTime.now());

        if (application.getStatus() == RecruiterApplicationStatus.APPROVED) {
            User applicant = application.getApplicant();
            applicant.setRole(Role.RECRUITER);
            userRepository.save(applicant);
        }

        return toResponse(repository.save(application));
    }

    private Map<String, String> validateAndSanitize(List<RecruiterFormField> fields, Map<String, String> input) {
        Set<String> allowedNames = fields.stream()
                .map(RecruiterFormField::getName)
                .collect(Collectors.toSet());
        Map<String, String> result = new LinkedHashMap<>();

        for (RecruiterFormField field : fields) {
            String rawValue = input.get(field.getName());
            String value = rawValue == null ? "" : rawValue.trim();

            if (field.isRequired() && value.isBlank()) {
                throw new IllegalArgumentException("Missing required field: " + field.getName());
            }
            if (!value.isBlank() && field.getType() == RecruiterFormFieldType.EMAIL && !value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new IllegalArgumentException("Invalid email field: " + field.getName());
            }
            if (!value.isBlank() && field.getType() == RecruiterFormFieldType.NUMBER && !value.matches("^-?\\d+(\\.\\d+)?$")) {
                throw new IllegalArgumentException("Invalid number field: " + field.getName());
            }
            result.put(field.getName(), value);
        }

        for (String key : input.keySet()) {
            if (!allowedNames.contains(key)) {
                throw new IllegalArgumentException("Unknown field: " + key);
            }
        }

        return result;
    }

    private RecruiterApplicationResponse toResponse(RecruiterApplication application) {
        // User reviewedBy = application.getReviewedBy();
        return new RecruiterApplicationResponse(
                application.getId(),
                application.getApplicant().getId(),
                application.getApplicant().getEmail(),
                application.getFormData(),
                application.getStatus(),
                // application.getReviewNote(),
                // reviewedBy == null ? null : reviewedBy.getId(),
                // application.getReviewedAt(),
                application.getCreatedAt());
    }
}
