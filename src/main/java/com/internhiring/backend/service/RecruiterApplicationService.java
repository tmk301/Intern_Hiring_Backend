package com.internhiring.backend.service;

import com.internhiring.backend.dto.BlindCvResponse;
import com.internhiring.backend.dto.MicroTaskSubmissionRecruiterResponse;
import com.internhiring.backend.dto.MicroTaskSubmissionSummaryResponse;
import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.dto.RecruiterApplicationResponse;
import com.internhiring.backend.dto.RecruiterApplicationReviewRequest;
import com.internhiring.backend.dto.RecruiterBlindDossierResponse;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.dto.UpdateRubricScoreRequest;
import com.internhiring.backend.dto.VivaProofSummaryResponse;
import com.internhiring.backend.dto.VivaSessionResponse;
import com.internhiring.backend.dto.CompanyResponse;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.CategoryKey;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.entity.CategoryOption;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.RecruiterApplication;
import com.internhiring.backend.entity.RecruiterApplicationStatus;
import com.internhiring.backend.entity.RecruiterFormField;
import com.internhiring.backend.entity.RecruiterFormFieldType;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CategoryOptionRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.dto.AddressCoordinateResponse;
import com.internhiring.backend.util.Translator;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import java.util.ArrayList;
import java.util.Collections;

@Service
public class RecruiterApplicationService {

    private static final ObjectMapper FALLBACK_OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final int MAX_REJECTION_TAGS = 10;
    private static final int MAX_REJECTION_NOTE_LENGTH = 1000;
    private static final Set<String> DEFAULT_REJECTION_TAGS = Set.of(
            "SKILL_GAP_TECHNICAL",
            "LACK_OF_PROBLEM_SOLVING",
            "COMMUNICATION_CLARITY",
            "POSITION_FILLED",
            "REQUIREMENT_MISMATCH",
            "INCOMPLETE_MICRO_TASK"
    );

    private final RecruiterApplicationRepository repository;
    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final JobApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final ObjectMapper objectMapper;
    private final RecruiterFormFieldService recruiterFormFieldService;
    private final SlaMetricsService slaMetricsService;
    private final CategoryOptionRepository categoryOptionRepository;
    private final MicroTaskSubmissionRepository microTaskSubmissionRepository;
    private final BlindCvService blindCvService;
    private final WorkAuthenticityService workAuthenticityService;
    private final MicroTaskService microTaskService;

    @Autowired
    public RecruiterApplicationService(
            RecruiterApplicationRepository repository,
            CompanyRepository companyRepository,
            UserRepository userRepository,
            JobApplicationRepository applicationRepository,
            JobRepository jobRepository,
            NotificationService notificationService,
            EmailService emailService,
            ObjectMapper objectMapper,
            RecruiterFormFieldService recruiterFormFieldService,
            SlaMetricsService slaMetricsService,
            CategoryOptionRepository categoryOptionRepository,
            MicroTaskSubmissionRepository microTaskSubmissionRepository,
            BlindCvService blindCvService,
            WorkAuthenticityService workAuthenticityService,
            MicroTaskService microTaskService) {
        this.repository = repository;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.applicationRepository = applicationRepository;
        this.jobRepository = jobRepository;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.objectMapper = objectMapper;
        this.recruiterFormFieldService = recruiterFormFieldService;
        this.slaMetricsService = slaMetricsService;
        this.categoryOptionRepository = categoryOptionRepository;
        this.microTaskSubmissionRepository = microTaskSubmissionRepository;
        this.blindCvService = blindCvService;
        this.workAuthenticityService = workAuthenticityService;
        this.microTaskService = microTaskService;
    }

    public RecruiterApplicationService(
            RecruiterApplicationRepository repository,
            CompanyRepository companyRepository,
            UserRepository userRepository,
            JobApplicationRepository applicationRepository,
            JobRepository jobRepository,
            NotificationService notificationService,
            EmailService emailService,
            ObjectMapper objectMapper,
            RecruiterFormFieldService recruiterFormFieldService,
            SlaMetricsService slaMetricsService,
            CategoryOptionRepository categoryOptionRepository,
            MicroTaskSubmissionRepository microTaskSubmissionRepository) {
        this(repository, companyRepository, userRepository, applicationRepository, jobRepository,
                notificationService, emailService, objectMapper, recruiterFormFieldService,
                slaMetricsService, categoryOptionRepository, microTaskSubmissionRepository, null, null, null);
    }

    public RecruiterApplicationService(
            RecruiterApplicationRepository repository,
            CompanyRepository companyRepository,
            UserRepository userRepository,
            JobApplicationRepository applicationRepository,
            JobRepository jobRepository,
            NotificationService notificationService,
            EmailService emailService,
            ObjectMapper objectMapper,
            RecruiterFormFieldService recruiterFormFieldService,
            SlaMetricsService slaMetricsService,
            CategoryOptionRepository categoryOptionRepository) {
        this(repository, companyRepository, userRepository, applicationRepository, jobRepository,
                notificationService, emailService, objectMapper, recruiterFormFieldService,
                slaMetricsService, categoryOptionRepository, null);
    }

    public RecruiterApplicationService(
            RecruiterApplicationRepository repository,
            CompanyRepository companyRepository,
            UserRepository userRepository,
            JobApplicationRepository applicationRepository,
            JobRepository jobRepository,
            NotificationService notificationService,
            EmailService emailService,
            ObjectMapper objectMapper,
            RecruiterFormFieldService recruiterFormFieldService) {
        this(repository, companyRepository, userRepository, applicationRepository, jobRepository,
                notificationService, emailService, objectMapper, recruiterFormFieldService, null, null, null);
    }

    private static final List<String> COMPANY_PROFILE_FIELDS = List.of(
            "logoUrl",
            "coverUrl",
            "companyFullName",
            "companyDisplayName",
            "taxCode",
            "billingAddress",
            "companySize",
            "companyPhone",
            "companyWebsite",
            "companyIntro",
            "addresses",
            "galleryUrls",
            "mapUrl"
    );

    private static final Set<String> REQUIRED_COMPANY_PROFILE_FIELDS = Set.of(
            "logoUrl",
            "coverUrl",
            "companyFullName",
            "companyDisplayName",
            "taxCode",
            "billingAddress",
            "companySize",
            "companyPhone",
            "addresses"
    );

    public List<RecruiterApplicationResponse> getApplications(RecruiterApplicationStatus status) {
        List<RecruiterApplication> applications = status == null
                ? repository.findAllByOrderByCreatedAtDesc()
                : repository.findByStatusOrderByCreatedAtDesc(status);
        return applications.stream().map(this::toResponse).toList();
    }

    public RecruiterApplicationResponse getApplication(Long id) {
        RecruiterApplication application = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Recruiter application not found: " + id));
        return toResponse(application);
    }

    public Optional<RecruiterApplicationResponse> getPendingApplication(User applicant) {
        return Optional.empty();
    }

    public CompanyResponse getCompanyProfile(User recruiter) {
        Company company = companyRepository.findByRecruiterId(recruiter.getId())
                .orElseThrow(() -> new IllegalArgumentException("Company profile not found"));
        return toCompanyResponse(company);
    }

    public CompanyResponse getCompanyProfileByRecruiterId(Long recruiterId) {
        Company company = companyRepository.findByRecruiterId(recruiterId)
                .orElseThrow(() -> new IllegalArgumentException("Company profile not found"));
        return toCompanyResponse(company);
    }

    public CompanyResponse getCompanyProfileById(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Company profile not found: " + companyId));
        return toCompanyResponse(company);
    }

    public List<CompanyResponse> getApprovedCompanyProfiles() {
        return companyRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toCompanyResponse)
                .toList();
    }

    @Transactional
    public CompanyResponse upsertCompanyProfile(User recruiter, RecruiterApplicationRequest request) {
        if (recruiter == null || (recruiter.getRole() != Role.RECRUITER && recruiter.getRole() != Role.ADMIN)) {
            throw new AccessDeniedException(Translator.toLocale("error.partner_plan_required_for_company"));
        }
        Map<String, String> sanitized = validateAndSanitize(recruiter, request.formData());
        Company saved = saveCompanyProfileFromData(sanitized, recruiter, null);
        return toCompanyResponse(saved);
    }

    @Transactional
    public RecruiterApplicationResponse submit(User applicant, RecruiterApplicationRequest request) {
        if (applicant != null && applicant.getRole() == Role.CANDIDATE) {
            throw new AccessDeniedException(Translator.toLocale("error.partner_plan_required_for_company"));
        }

        Map<String, String> sanitized = validateAndSanitize(applicant, request.formData());

        RecruiterApplication application = new RecruiterApplication();
        application.setApplicant(applicant);
        application.setFormData(sanitized);

        if (applicant != null && (applicant.getRole() == Role.RECRUITER || applicant.getRole() == Role.ADMIN)) {
            application.setStatus(RecruiterApplicationStatus.APPROVED);
            application.setReviewedAt(LocalDateTime.now());
            RecruiterApplication saved = repository.save(application);
            saveCompanyProfileFromData(sanitized, applicant, saved);
            return toResponse(saved);
        }

        application.setStatus(RecruiterApplicationStatus.PENDING);
        return toResponse(repository.save(application));
    }

    @Transactional
    public RecruiterApplicationResponse review(Long id, User reviewer, RecruiterApplicationReviewRequest request) {
        RecruiterApplication application = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Recruiter application not found: " + id));

        if (application.getStatus() != RecruiterApplicationStatus.PENDING) {
            throw new IllegalStateException("Only pending recruiter applications can be reviewed");
        }

        application.setStatus(Boolean.TRUE.equals(request.approved())
                ? RecruiterApplicationStatus.APPROVED
                : RecruiterApplicationStatus.REJECTED);
        application.setReviewNote(request.reviewNote());
        application.setReviewedBy(reviewer);
        application.setReviewedAt(LocalDateTime.now());

        if (application.getStatus() == RecruiterApplicationStatus.APPROVED) {
            User applicant = application.getApplicant();
            applicant.setRole(Role.RECRUITER);
            userRepository.save(applicant);
            saveCompanyProfile(application, applicant);
        }

        return toResponse(repository.save(application));
    }

    private Map<String, String> validateAndSanitize(User applicant, Map<String, String> input) {
        Map<String, String> safeInput = input == null ? Map.of() : input;
        List<RecruiterFormField> activeFields = recruiterFormFieldService == null
                ? List.of()
                : recruiterFormFieldService.getActiveEntities();

        Set<String> allowedNames = new LinkedHashSet<>(COMPANY_PROFILE_FIELDS);
        for (RecruiterFormField field : activeFields) {
            allowedNames.add(field.getName());
        }

        for (String key : safeInput.keySet()) {
            if (!allowedNames.contains(key)) {
                throw new IllegalArgumentException("Unknown field: " + key);
            }
        }

        Map<String, String> result = new LinkedHashMap<>();

        for (String fieldName : COMPANY_PROFILE_FIELDS) {
            String rawValue = safeInput.get(fieldName);
            String value = rawValue == null ? "" : rawValue.trim();

            if (REQUIRED_COMPANY_PROFILE_FIELDS.contains(fieldName) && value.isBlank()) {
                throw new IllegalArgumentException("Missing required field: " + fieldName);
            }
            result.put(fieldName, value);
        }

        for (RecruiterFormField field : activeFields) {
            String fieldName = field.getName();
            String rawValue = safeInput.get(fieldName);
            String value = rawValue == null ? "" : rawValue.trim();

            if (field.isRequired() && value.isBlank()) {
                throw new IllegalArgumentException("Missing required field: " + fieldName);
            }

            if (!value.isBlank()) {
                if (field.getValidationRegex() != null && !field.getValidationRegex().isBlank()
                        && !Pattern.matches(field.getValidationRegex(), value)) {
                    throw new IllegalArgumentException("Invalid format for field: " + fieldName);
                }
                if (field.getType() == RecruiterFormFieldType.EMAIL
                        && !value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                    throw new IllegalArgumentException("Invalid format for field: " + fieldName);
                }
                if (field.getType() == RecruiterFormFieldType.NUMBER
                        && !value.matches("^-?\\d+(\\.\\d+)?$")) {
                    throw new IllegalArgumentException("Invalid format for field: " + fieldName);
                }
            }
            result.put(fieldName, value);
        }

        validateMaxLength(result, "companyFullName", 255);
        validateMaxLength(result, "companyDisplayName", 255);
        validateMaxLength(result, "companyIntro", 5000);
        validatePattern(result, "taxCode", "[0-9-]+");
        validatePattern(result, "companyPhone", "[0-9+\\s]+");
        validateWebsite(result.get("companyWebsite"));
        validateDuplicateTaxCode(applicant, result.get("taxCode"));

        return result;
    }

    private void validateMaxLength(Map<String, String> values, String key, int maxLength) {
        String value = values.get(key);
        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException("Field too long: " + key);
        }
    }

    private void validatePattern(Map<String, String> values, String key, String regex) {
        String value = values.get(key);
        if (value != null && !value.isBlank() && !value.matches(regex)) {
            throw new IllegalArgumentException("Invalid format for field: " + key);
        }
    }

    private void validateWebsite(String value) {
        if (value == null || value.isBlank()) return;

        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (!Arrays.asList("http", "https").contains(scheme) || uri.getHost() == null) {
                throw new IllegalArgumentException("Invalid format for field: companyWebsite");
            }
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Invalid format for field: companyWebsite");
        }
    }

    private void validateDuplicateTaxCode(User applicant, String taxCode) {
        if (taxCode == null || taxCode.isBlank()) return;

        if (companyRepository.existsByTaxCodeIgnoreCaseAndRecruiterIdNot(taxCode, applicant.getId())) {
            throw new IllegalArgumentException(Translator.toLocale("error.tax_code_registered"));
        }
    }

    //Lay danh sach dia chi dang ky cua cong ty va chuyen doi tu chu thanh toa do XY
    public List<AddressCoordinateResponse> searchCompanyAddressesByLocation(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return Collections.emptyList();
        }
        
        String lowerKeyword = keyword.trim().toLowerCase();
        
        List<Company> companies = companyRepository.findAll();
        List<AddressCoordinateResponse> result = new ArrayList<>();

        for (Company company : companies) {
            String jsonAddresses = company.getAddresses();
            if (jsonAddresses == null || jsonAddresses.isBlank()) {
                continue;
            }

            try {
                List<Map<String, Object>> addressList = effectiveObjectMapper().readValue(
                        jsonAddresses,
                        new TypeReference<List<Map<String, Object>>>() {}
                );

                for (Map<String, Object> addr : addressList) {
                    String detail = (String) addr.get("detail");
                    String district = (String) addr.get("district");
                    String province = (String) addr.get("province");
                    
                    String fullAddress = java.util.stream.Stream.of(detail, district, province)
                            .filter(s -> s != null && !s.isBlank())
                            .map(String::trim)
                            .collect(Collectors.joining(", "));

                    if (fullAddress.toLowerCase().contains(lowerKeyword)) {
                        
                        double[] coordinates = callGeocodingAPI(fullAddress);
                        
                        result.add(new AddressCoordinateResponse(
                                company.getId(),
                                company.getCompanyDisplayName(),
                                fullAddress,
                                coordinates[0],
                                coordinates[1]
                        ));
                    }
                }
            } catch (Exception e) {
                System.err.println("Error processing address for Company ID " + company.getId() + ": " + e.getMessage());
            }
        }

        return result;
    }
    private double[] callGeocodingAPI(String fullAddress) {
        return new double[]{106.6980, 10.7724}; 
    }

    private void saveCompanyProfile(RecruiterApplication application, User recruiter) {
        saveCompanyProfileFromData(application.getFormData(), recruiter, application);
    }

    private Company saveCompanyProfileFromData(Map<String, String> formData, User recruiter, RecruiterApplication application) {
        Company company = companyRepository.findByRecruiterId(recruiter.getId()).orElseGet(Company::new);

        company.setRecruiter(recruiter);
        if (application != null) {
            company.setRecruiterApplication(application);
        }
        company.setLogoUrl(requiredValue(formData, "logoUrl"));
        company.setCoverUrl(requiredValue(formData, "coverUrl"));
        company.setCompanyFullName(requiredValue(formData, "companyFullName"));
        company.setCompanyDisplayName(requiredValue(formData, "companyDisplayName"));
        company.setTaxCode(requiredValue(formData, "taxCode"));
        company.setBillingAddress(requiredValue(formData, "billingAddress"));
        company.setCompanySize(requiredValue(formData, "companySize"));
        company.setCompanyPhone(requiredValue(formData, "companyPhone"));
        company.setCompanyWebsite(blankToNull(formData.get("companyWebsite")));
        company.setCompanyIntro(blankToNull(formData.get("companyIntro")));
        company.setAddresses(requiredValue(formData, "addresses"));
        company.setGalleryUrls(blankToNull(formData.get("galleryUrls")));
        company.setMapUrl(blankToNull(formData.get("mapUrl")));

        return companyRepository.save(company);
    }

    private String requiredValue(Map<String, String> formData, String key) {
        String value = formData.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + key);
        }
        return value.trim();
    }

    private String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isBlank() ? null : trimmed;
    }

    private RecruiterApplicationResponse toResponse(RecruiterApplication application) {
        User reviewedBy = application.getReviewedBy();
        return new RecruiterApplicationResponse(
                application.getId(),
                application.getApplicant().getId(),
                application.getApplicant().getEmail(),
                application.getFormData(),
                application.getStatus(),
                application.getReviewNote(),
                reviewedBy == null ? null : reviewedBy.getId(),
                application.getReviewedAt(),
                application.getCreatedAt());
    }

    private CompanyResponse toCompanyResponse(Company company) {
        User recruiter = company.getRecruiter();
        RecruiterApplication recruiterApplication = company.getRecruiterApplication();

        return new CompanyResponse(
                company.getId(),
                recruiter == null ? null : recruiter.getId(),
                recruiter == null ? null : recruiter.getEmail(),
                recruiterApplication == null ? null : recruiterApplication.getId(),
                company.getLogoUrl(),
                company.getCoverUrl(),
                company.getCompanyFullName(),
                company.getCompanyDisplayName(),
                company.getTaxCode(),
                company.getBillingAddress(),
                company.getCompanySize(),
                company.getCompanyPhone(),
                company.getCompanyWebsite(),
                company.getCompanyIntro(),
                company.getAddresses(),
                company.getGalleryUrls(),
                company.getMapUrl(),
                company.getCreatedAt(),
                company.getUpdatedAt(),
                SlaMetricsService.toCompanySlaMetrics(company),
                recruiter != null && recruiter.hasActiveMembership());
    }

    @Transactional(readOnly = true)
    public List<RecruiterBlindDossierResponse> compareApplicationDossiers(
            Long jobId, List<Long> applicationIds, Long recruiterId) {
        User recruiter = userRepository.findById(recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found"));
        if (!recruiter.hasActiveMembership()) {
            throw new AccessDeniedException(Translator.toLocale("error.partner_feature_only"));
        }
        requireOwnedJob(jobId, recruiterId);
        List<Long> distinctIds = applicationIds == null ? List.of()
                : applicationIds.stream().filter(id -> id != null).distinct().toList();
        if (distinctIds.size() < 2 || distinctIds.size() > 3) {
            throw new IllegalArgumentException("Please select between 2 and 3 distinct applications to compare");
        }
        return distinctIds.stream()
                .map(appId -> getApplicationDossier(jobId, appId, recruiterId))
                .toList();
    }

    // // Duyet CV
    // Lấy danh sách CV ứng tuyển của 1 Job
    public List<CandidateApplicationResponse> getApplicationsForJob(Long jobId, Long recruiterId) {

        requireOwnedJob(jobId, recruiterId);

        List<JobApplication> visibleApplications = applicationRepository.findByJobId(jobId).stream()
                .filter(app -> app.getStatus() != JobApplicationStatus.IN_PROGRESS
                        && app.getStatus() != JobApplicationStatus.AWAITING_DEFENSE)
                .toList();

        Map<Long, MicroTaskSubmission> submissionsByAppId = loadSubmissionsByApplicationId(visibleApplications);

        return visibleApplications.stream()
                .map(app -> toCandidateApplicationResponse(app, submissionsByAppId.get(app.getId())))
                .collect(Collectors.toList());
    }

    private Map<Long, MicroTaskSubmission> loadSubmissionsByApplicationId(List<JobApplication> applications) {
        if (microTaskSubmissionRepository == null || applications == null || applications.isEmpty()) {
            return Map.of();
        }
        List<Long> applicationIds = applications.stream()
                .map(JobApplication::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (applicationIds.isEmpty()) {
            return Map.of();
        }
        return microTaskSubmissionRepository.findByApplicationIdIn(applicationIds).stream()
                .filter(submission -> submission.getApplication() != null && submission.getApplication().getId() != null)
                .collect(Collectors.toMap(
                        submission -> submission.getApplication().getId(),
                        submission -> submission,
                        (existing, replacement) -> existing
                ));
    }

    /** Ensures the job exists and belongs to the recruiter; hides other recruiters' jobs as not found. */
    private Job requireOwnedJob(Long jobId, Long recruiterId) {
        return jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(jobId, recruiterId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.job_not_found")));
    }

    private CandidateApplicationResponse toCandidateApplicationResponse(
            JobApplication app,
            MicroTaskSubmission submission) {
        User applicant = app.getApplicant();
        Job job = app.getJob();
        boolean masked = app.isBlind() && app.getUnmaskedAt() == null;

        Long applicantId;
        String applicantName;
        String applicantEmail;
        String appliedCvUrl;
        if (masked) {
            // Zero-Leak Blind Mode: hide real candidate identity and CV until unmasked.
            applicantId = null;
            applicantName = app.getAnonymousCode();
            applicantEmail = null;
            appliedCvUrl = null;
        } else {
            applicantId = applicant == null ? null : applicant.getId();
            applicantName = applicant != null ? applicant.getFirstName() + " " + applicant.getLastName() : "Unknown";
            applicantEmail = applicant != null ? applicant.getEmail() : "Unknown";
            appliedCvUrl = app.getAppliedCvUrl();
        }

        WorkAuthenticityProof proof = app.getAuthenticityProof();
        VivaProofSummaryResponse vivaSummary = proof == null ? null : new VivaProofSummaryResponse(
                proof.getId(),
                proof.getArtifactType(),
                proof.getBlindTitle(),
                proof.getAuthenticityScore(),
                proof.getVerdict(),
                parseRejectionTags(proof.getAuthenticityFlagsJson()),
                proof.getCompletedAt()
        );

        return new CandidateApplicationResponse(
                app.getId(),
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getType(),
                job.getExperience(),
                applicantId,
                applicantName,
                applicantEmail,
                appliedCvUrl,
                app.getStatus().name(),
                app.getAppliedAt(),
                app.getAnonymousCode(),
                app.isBlind(),
                app.getSlaDeadlineAt(),
                app.getSlaOverdueAt(),
                app.getFirstRespondedAt(),
                app.getSlaMet(),
                app.getStatus() == JobApplicationStatus.OVERDUE,
                parseRejectionTags(app.getRejectionTags()),
                app.getRejectionNote(),
                toMicroTaskSummary(submission),
                job.resolveEffectiveBlindScreeningMode(),
                app.getBlindCv() != null,
                vivaSummary
        );
    }

    @Transactional(readOnly = true)
    public RecruiterBlindDossierResponse getApplicationDossier(Long jobId, Long applicationId, Long recruiterId) {
        Job job = requireOwnedJob(jobId, recruiterId);
        JobApplication app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.application_not_found")));

        if (app.getJob() == null || !app.getJob().getId().equals(jobId)) {
            throw new IllegalArgumentException(Translator.toLocale("error.application_mismatch"));
        }
        if (app.getStatus() == JobApplicationStatus.IN_PROGRESS
                || app.getStatus() == JobApplicationStatus.AWAITING_DEFENSE) {
            throw new IllegalArgumentException(Translator.toLocale("error.micro_task_submission_not_ready"));
        }

        boolean unmasked = !app.isBlind() || app.getUnmaskedAt() != null;
        User applicant = app.getApplicant();

        Long applicantId = null;
        String applicantName = null;
        String applicantEmail = null;
        String applicantPhone = null;
        String applicantAvatarUrl = null;
        String appliedCvUrl = null;

        if (unmasked) {
            if (applicant != null) {
                applicantId = applicant.getId();
                applicantName = (applicant.getFirstName() != null ? applicant.getFirstName() : "")
                        + " "
                        + (applicant.getLastName() != null ? applicant.getLastName() : "");
                applicantName = applicantName.trim();
                applicantEmail = applicant.getEmail();
                applicantPhone = applicant.getPhoneNumber();
                applicantAvatarUrl = applicant.getAvatarUrl();
            }
            appliedCvUrl = app.getAppliedCvUrl();
            if ((appliedCvUrl == null || appliedCvUrl.isBlank()) && app.getBlindCv() != null) {
                appliedCvUrl = app.getBlindCv().getSourceCvUrl();
            }
            if ((appliedCvUrl == null || appliedCvUrl.isBlank()) && applicant != null) {
                appliedCvUrl = resolveCandidateDefaultCvUrl(applicant);
            }
        }

        BlindCvResponse blindCvResp = null;
        CandidateBlindCv blindCv = app.getBlindCv();
        if (blindCv != null && blindCvService != null) {
            BlindCvResponse fullBlindCv = blindCvService.toResponse(blindCv);
            blindCvResp = unmasked ? fullBlindCv : fullBlindCv.toRecruiterBlindView();
        }

        VivaSessionResponse proofResp = null;
        WorkAuthenticityProof proof = app.getAuthenticityProof();
        if (proof != null && workAuthenticityService != null) {
            proofResp = workAuthenticityService.toSessionResponse(proof, !unmasked);
        }

        MicroTaskSubmissionRecruiterResponse microTaskResp = null;
        if (microTaskService != null
                && microTaskSubmissionRepository != null
                && microTaskSubmissionRepository.findByApplicationId(app.getId()).isPresent()) {
            microTaskResp = microTaskService.getSubmissionForRecruiter(jobId, applicationId, recruiterId);
        }

        ParsedRubric parsedRubric = parseRubricJson(app.getRecruiterRubricScoresJson());

        return new RecruiterBlindDossierResponse(
                app.getId(),
                job.getId(),
                job.getTitle(),
                job.resolveEffectiveBlindScreeningMode(),
                RecruiterJobResponse.parseFocusTags(job.getEvaluationFocusTags()),
                app.getAnonymousCode(),
                app.isBlind(),
                unmasked,
                app.getUnmaskedAt(),
                app.getStatus().name(),
                app.getAppliedAt(),
                app.getSlaDeadlineAt(),
                applicantId,
                applicantName,
                applicantEmail,
                applicantPhone,
                applicantAvatarUrl,
                appliedCvUrl,
                blindCvResp,
                proofResp,
                microTaskResp,
                parsedRubric.scores(),
                parsedRubric.note()
        );
    }

    @Transactional
    public RecruiterBlindDossierResponse updateRubricScores(
            Long jobId,
            Long applicationId,
            UpdateRubricScoreRequest request,
            Long recruiterId) {
        requireOwnedJob(jobId, recruiterId);
        JobApplication app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException(Translator.toLocale("error.application_not_found")));

        if (app.getJob() == null || !app.getJob().getId().equals(jobId)) {
            throw new IllegalArgumentException(Translator.toLocale("error.application_mismatch"));
        }

        Map<String, Integer> sanitized = new LinkedHashMap<>();
        if (request != null && request.scores() != null) {
            for (Map.Entry<String, Integer> entry : request.scores().entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) continue;
                int val = entry.getValue();
                if (val < 0 || val > 100) {
                    throw new IllegalArgumentException("Rubric score must be between 0 and 100");
                }
                sanitized.put(entry.getKey().trim(), val);
                if (sanitized.size() >= 12) break;
            }
        }
        String note = request != null ? blankToNull(request.note()) : null;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("scores", sanitized);
        payload.put("note", note);
        payload.put("updatedAt", LocalDateTime.now().toString());
        try {
            app.setRecruiterRubricScoresJson(effectiveObjectMapper().writeValueAsString(payload));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize rubric scores", e);
        }
        applicationRepository.save(app);

        return getApplicationDossier(jobId, applicationId, recruiterId);
    }

    private ParsedRubric parseRubricJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return new ParsedRubric(Map.of(), null);
        }
        try {
            Map<String, Object> root = effectiveObjectMapper().readValue(
                    rawJson, new TypeReference<Map<String, Object>>() {});
            Map<String, Integer> scores = new LinkedHashMap<>();
            Object rawScores = root.get("scores");
            if (rawScores instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() instanceof Number num) {
                        scores.put(String.valueOf(entry.getKey()), num.intValue());
                    }
                }
            }
            String note = root.get("note") instanceof String s ? s : null;
            return new ParsedRubric(scores, note);
        } catch (Exception ignored) {
            return new ParsedRubric(Map.of(), null);
        }
    }

    private record ParsedRubric(Map<String, Integer> scores, String note) {
    }

    private MicroTaskSubmissionSummaryResponse toMicroTaskSummary(MicroTaskSubmission submission) {
        if (submission == null) {
            return null;
        }
        boolean defenseAnswered = submission.getDefenseAnswer() != null
                && !submission.getDefenseAnswer().isBlank();
        return new MicroTaskSubmissionSummaryResponse(
                submission.getSubmittedAt(),
                submission.getAuthenticityLevel(),
                parseRejectionTags(submission.getAuthenticityFlags()),
                defenseAnswered,
                submission.getTotalPasteEvents(),
                submission.getMaxPasteChars(),
                submission.getTotalTabSwitches()
        );
    }

    @Transactional
    public void updateApplicationStatus(Long jobId, Long applicationId, String status, Long recruiterId) {
        updateApplicationStatus(jobId, applicationId, status, null, null, recruiterId);
    }

    @Transactional
    public void updateApplicationStatus(
            Long jobId,
            Long applicationId,
            String status,
            List<String> rejectionTags,
            String rejectionNote,
            Long recruiterId) {
        requireOwnedJob(jobId, recruiterId);
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.application_not_found")));

        if (!application.getJob().getId().equals(jobId)) {
            throw new RuntimeException(Translator.toLocale("error.application_mismatch"));
        }

        JobApplicationStatus targetStatus = parseDecision(status);
        JobApplicationStatus previousStatus = application.getStatus();
        if (!isValidStatusTransition(application, targetStatus)) {
            throw new RuntimeException(Translator.toLocale("error.invalid_status", new Object[]{status}));
        }

        List<String> validatedRejectionTags = List.of();
        Map<String, String> rejectionTagLabels = Map.of();
        String normalizedRejectionNote = null;

        if (targetStatus == JobApplicationStatus.REJECTED) {
            RejectionReasonCatalog catalog = loadRejectionReasonCatalog();
            validatedRejectionTags = validateRejectionTags(rejectionTags, catalog.allowedTags());
            rejectionTagLabels = catalog.labels();
            normalizedRejectionNote = validateRejectionNote(rejectionNote);
            application.setRejectionTags(serializeRejectionTags(validatedRejectionTags));
            application.setRejectionNote(normalizedRejectionNote);
        }

        LocalDateTime now = LocalDateTime.now();
        if (targetStatus == JobApplicationStatus.SHORTLISTED
                && application.isBlind()
                && application.getUnmaskedAt() == null) {
            application.setUnmaskedAt(now);
            if (application.getAppliedCvUrl() == null || application.getAppliedCvUrl().isBlank()) {
                String sourceBlindCvUrl = application.getBlindCv() != null
                        ? blankToNull(application.getBlindCv().getSourceCvUrl())
                        : null;
                String resolvedCvUrl = sourceBlindCvUrl != null
                        ? sourceBlindCvUrl
                        : resolveCandidateDefaultCvUrl(application.getApplicant());
                if (resolvedCvUrl != null) {
                    application.setAppliedCvUrl(resolvedCvUrl);
                }
            }
        }

        application.setStatus(targetStatus);
        if (slaMetricsService != null) {
            slaMetricsService.recordFirstResponse(recruiterId, application, previousStatus, now);
        }
        applicationRepository.save(application);

        String title;
        String message;
        if (targetStatus == JobApplicationStatus.ACCEPTED) {
            title = Translator.toLocale("notification.application.approved.title");
            message = Translator.toLocale("notification.application.approved.desc");
        } else if (targetStatus == JobApplicationStatus.SHORTLISTED) {
            title = Translator.toLocale("notification.application.shortlisted.title");
            message = Translator.toLocale("notification.application.shortlisted.desc");
        } else {
            title = Translator.toLocale("notification.application.rejected.title");
            message = Translator.toLocale("notification.application.rejected.desc");
        }

        User applicant = application.getApplicant();
        // In-app notification only; custom HTML email is sent below to avoid duplicate emails.
        notificationService.sendNotification(
                applicant,
                application,
                title,
                message,
                "APPLICATION_" + targetStatus.name(),
                false
        );

        if (applicant != null && applicant.isEmailNotificationsEnabled() && applicant.getEmail() != null) {
            String emailSubject = Translator.toLocale("email.subject.application_result", new Object[]{title});
            String emailBody = buildApplicationResultEmail(
                    applicant.getFirstName() + " " + applicant.getLastName(),
                    application.getJob().getTitle(),
                    targetStatus,
                    validatedRejectionTags,
                    rejectionTagLabels,
                    normalizedRejectionNote
            );
            emailService.sendEmail(applicant.getEmail(), emailSubject, emailBody);
        }
    }

    /** Recruiters may transition applications to SHORTLISTED, ACCEPTED, or REJECTED, case-insensitive. */
    private JobApplicationStatus parseDecision(String status) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!normalized.equals(JobApplicationStatus.SHORTLISTED.name())
                && !normalized.equals(JobApplicationStatus.ACCEPTED.name())
                && !normalized.equals(JobApplicationStatus.REJECTED.name())) {
            throw new RuntimeException(Translator.toLocale("error.invalid_status", new Object[]{status}));
        }
        return JobApplicationStatus.valueOf(normalized);
    }

    private boolean isValidStatusTransition(JobApplication application, JobApplicationStatus targetStatus) {
        JobApplicationStatus currentStatus = application.getStatus();
        if (currentStatus == null) {
            return false;
        }
        return switch (currentStatus) {
            case PENDING -> targetStatus == JobApplicationStatus.SHORTLISTED
                    || targetStatus == JobApplicationStatus.ACCEPTED
                    || targetStatus == JobApplicationStatus.REJECTED;
            case BLIND_REVIEW -> targetStatus == JobApplicationStatus.SHORTLISTED
                    || targetStatus == JobApplicationStatus.REJECTED;
            case OVERDUE -> targetStatus == JobApplicationStatus.SHORTLISTED
                    || targetStatus == JobApplicationStatus.REJECTED
                    || (targetStatus == JobApplicationStatus.ACCEPTED && !application.isBlind());
            case SHORTLISTED -> targetStatus == JobApplicationStatus.ACCEPTED
                    || targetStatus == JobApplicationStatus.REJECTED;
            default -> false;
        };
    }

    private RejectionReasonCatalog loadRejectionReasonCatalog() {
        List<CategoryOption> options = categoryOptionRepository == null
                ? List.of()
                : categoryOptionRepository.findByCategoryKeyAndActiveTrueOrderBySortOrderAscLabelAsc(
                        CategoryKey.REJECTION_REASONS);
        if (options == null || options.isEmpty()) {
            return new RejectionReasonCatalog(DEFAULT_REJECTION_TAGS, Map.of());
        }
        Set<String> allowedTags = new LinkedHashSet<>();
        Map<String, String> labels = new LinkedHashMap<>();
        for (CategoryOption option : options) {
            if (option == null || option.getValue() == null || option.getValue().isBlank()) {
                continue;
            }
            String value = option.getValue().trim();
            allowedTags.add(value);
            if (option.getLabel() != null && !option.getLabel().isBlank()) {
                labels.putIfAbsent(value, option.getLabel().trim());
            }
        }
        if (allowedTags.isEmpty()) {
            return new RejectionReasonCatalog(DEFAULT_REJECTION_TAGS, Map.of());
        }
        return new RejectionReasonCatalog(allowedTags, labels);
    }

    private List<String> validateRejectionTags(List<String> rawTags, Set<String> allowedTags) {
        List<String> normalized = rawTags == null
                ? List.of()
                : rawTags.stream()
                        .filter(tag -> tag != null && !tag.isBlank())
                        .map(String::trim)
                        .distinct()
                        .toList();

        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(Translator.toLocale("error.rejection_tags_required"));
        }
        if (normalized.size() > MAX_REJECTION_TAGS) {
            throw new IllegalArgumentException(
                    Translator.toLocale("error.rejection_tags_limit", new Object[]{MAX_REJECTION_TAGS}));
        }
        for (String tag : normalized) {
            if (!allowedTags.contains(tag)) {
                throw new IllegalArgumentException(
                        Translator.toLocale("error.invalid_rejection_tag", new Object[]{tag}));
            }
        }
        return normalized;
    }

    private String validateRejectionNote(String rawNote) {
        String normalized = blankToNull(rawNote);
        if (normalized != null && normalized.length() > MAX_REJECTION_NOTE_LENGTH) {
            throw new IllegalArgumentException(
                    Translator.toLocale("error.rejection_note_too_long", new Object[]{MAX_REJECTION_NOTE_LENGTH}));
        }
        return normalized;
    }

    private String serializeRejectionTags(List<String> tags) {
        try {
            return effectiveObjectMapper().writeValueAsString(tags);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to serialize rejection tags", e);
        }
    }

    private List<String> parseRejectionTags(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = effectiveObjectMapper().readValue(rawJson, STRING_LIST_TYPE);
            if (parsed == null) {
                return List.of();
            }
            return parsed.stream()
                    .filter(tag -> tag != null && !tag.isBlank())
                    .toList();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private ObjectMapper effectiveObjectMapper() {
        return objectMapper != null ? objectMapper : FALLBACK_OBJECT_MAPPER;
    }

    private String buildApplicationResultEmail(
            String name,
            String jobTitle,
            JobApplicationStatus status,
            List<String> rejectionTags,
            Map<String, String> rejectionTagLabels,
            String rejectionNote) {
        String statusColor;
        String statusText;
        String statusBody;
        if (status == JobApplicationStatus.ACCEPTED) {
            statusColor = "#22c55e";
            statusText = Translator.toLocale("email.result.status.accepted");
            statusBody = Translator.toLocale("email.result.body.accepted");
        } else if (status == JobApplicationStatus.SHORTLISTED) {
            statusColor = "#0284c7";
            statusText = Translator.toLocale("email.result.status.shortlisted");
            statusBody = Translator.toLocale("email.result.body.shortlisted");
        } else {
            statusColor = "#ef4444";
            statusText = Translator.toLocale("email.result.status.rejected");
            statusBody = Translator.toLocale("email.result.body.rejected");
        }

        StringBuilder feedbackSection = new StringBuilder();
        if (status == JobApplicationStatus.REJECTED && rejectionTags != null && !rejectionTags.isEmpty()) {
            feedbackSection.append("  <div style='margin: 20px 0; padding: 15px; background-color: #fef2f2; border: 1px solid #fecaca; border-radius: 8px;'>")
                    .append("    <p style='margin: 0 0 8px 0; font-size: 14px; font-weight: 600; color: #991b1b;'>")
                    .append(Translator.toLocale("email.result.rejection_reasons_label"))
                    .append("</p>")
                    .append("    <ul style='margin: 0; padding-left: 20px; color: #7f1d1d; font-size: 14px; line-height: 1.5;'>");
            for (String tag : rejectionTags) {
                String label = rejectionTagLabels != null ? rejectionTagLabels.get(tag) : null;
                String displayText = (label != null && !label.isBlank()) ? label : tag;
                feedbackSection.append("      <li style='margin: 4px 0;'>")
                        .append(escapeHtml(displayText))
                        .append("</li>");
            }
            feedbackSection.append("    </ul>");
            if (rejectionNote != null && !rejectionNote.isBlank()) {
                feedbackSection.append("    <p style='margin: 12px 0 4px 0; font-size: 14px; font-weight: 600; color: #991b1b;'>")
                        .append(Translator.toLocale("email.result.rejection_note_label"))
                        .append("</p>")
                        .append("    <p style='margin: 0; color: #7f1d1d; font-size: 14px; line-height: 1.5;'>")
                        .append(escapeHtml(rejectionNote).replace("\n", "<br/>"))
                        .append("</p>");
            }
            feedbackSection.append("  </div>");
        }

        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{escapeHtml(name)}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.result.body1", new Object[]{escapeHtml(jobTitle)}) +
                "  </p>" +
                "  <div style='margin: 25px 0; padding: 15px; background-color: #f8fafc; border-left: 5px solid " + statusColor + ";'>" +
                "    <p style='margin: 0; font-size: 14px; color: #475569;'>" + Translator.toLocale("email.result.status_label") + "</p>" +
                "    <h3 style='margin: 5px 0 0 0; color: " + statusColor + "; font-size: 18px;'>" + statusText + "</h3>" +
                "  </div>" +
                feedbackSection +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + statusBody +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private String resolveCandidateDefaultCvUrl(User applicant) {
        if (applicant == null || applicant.getCvList() == null || applicant.getCvList().isEmpty()) {
            return null;
        }
        Optional<String> defaultCv = applicant.getCvList().stream()
                .filter(cv -> cv != null && Boolean.TRUE.equals(cv.getIsDefault())
                        && cv.getUrl() != null && !cv.getUrl().isBlank())
                .map(CvItem::getUrl)
                .findFirst();
        if (defaultCv.isPresent()) {
            return defaultCv.get();
        }
        return applicant.getCvList().stream()
                .filter(cv -> cv != null && cv.getUrl() != null && !cv.getUrl().isBlank())
                .map(CvItem::getUrl)
                .findFirst()
                .orElse(null);
    }

    private record RejectionReasonCatalog(Set<String> allowedTags, Map<String, String> labels) {
    }
}
