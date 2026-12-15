package com.internhiring.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.dto.VivaProofSummaryResponse;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.repository.CandidateBlindCvRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import com.internhiring.backend.util.Translator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class JobApplicationService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JobApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final JobService jobService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final CandidateBlindCvRepository blindCvRepository;
    private final WorkAuthenticityProofRepository workProofRepository;

    @Autowired
    public JobApplicationService(
            JobApplicationRepository applicationRepository,
            UserRepository userRepository,
            JobRepository jobRepository,
            JobService jobService,
            NotificationService notificationService,
            EmailService emailService,
            CandidateBlindCvRepository blindCvRepository,
            WorkAuthenticityProofRepository workProofRepository) {
        this.applicationRepository = applicationRepository;
        this.userRepository = userRepository;
        this.jobRepository = jobRepository;
        this.jobService = jobService;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.blindCvRepository = blindCvRepository;
        this.workProofRepository = workProofRepository;
    }

    public JobApplicationService(
            JobApplicationRepository applicationRepository,
            UserRepository userRepository,
            JobRepository jobRepository,
            JobService jobService,
            NotificationService notificationService,
            EmailService emailService) {
        this(applicationRepository, userRepository, jobRepository, jobService, notificationService, emailService, null, null);
    }

    @Transactional
    public void applyForJob(Long jobId, Long applicantId, ApplyJobRequest request) {

        if (applicationRepository.existsByJobIdAndApplicantId(jobId, applicantId)) {
            throw new RuntimeException(Translator.toLocale("error.already_applied"));
        }

        User user = userRepository.findById(applicantId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.candidate_not_found")));

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.job_not_found")));

        if (job.getDeletedAt() != null || job.isHidden() || job.getStatus() != JobStatus.APPROVED) {
            throw new RuntimeException(Translator.toLocale("error.job_closed"));
        }

        if (job.getApplicationDeadline() != null && job.getApplicationDeadline().isBefore(LocalDate.now())) {
            jobService.hideExpiredJobInNewTransaction(job.getId());
            throw new RuntimeException(Translator.toLocale("error.job_expired"));
        }

        BlindScreeningMode screeningMode = job.resolveEffectiveBlindScreeningMode();
        if (screeningMode == BlindScreeningMode.MICRO_TASK) {
            throw new IllegalArgumentException(Translator.toLocale("error.blind_job_requires_micro_task"));
        }

        if (screeningMode == BlindScreeningMode.BLIND_CV_ONLY || screeningMode == BlindScreeningMode.BLIND_CV_WITH_VIVA) {
            applyWithBlindPassport(job, user, screeningMode, request);
            return;
        }

        // Standard CV flow
        if (user.getCvList() == null || user.getCvList().isEmpty()) {
            throw new RuntimeException(Translator.toLocale("error.no_cv"));
        }

        String requestedCvId = request != null ? request.getCvId() : null;
        if (requestedCvId == null || requestedCvId.isBlank()) {
            throw new IllegalArgumentException(Translator.toLocale("cv.id.not_blank"));
        }

        String verifiedCvUrl = user.getCvList().stream()
                .filter(cv -> cv != null && requestedCvId.equals(cv.getId()))
                .map(CvItem::getUrl)
                .findFirst()
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.invalid_cv")));

        int slaDays = (job.getSlaDays() >= 3 && job.getSlaDays() <= 14) ? job.getSlaDays() : 7;

        JobApplication application = new JobApplication();
        application.setJob(job);
        application.setApplicant(user);
        application.setAppliedCvUrl(verifiedCvUrl);
        application.setStatus(JobApplicationStatus.PENDING);
        application.setBlind(false);
        application.setSlaDeadlineAt(LocalDateTime.now().plusDays(slaDays));
        application.setSlaReminderSent(false);

        try {
            // saveAndFlush surfaces the unique (job_id, applicant_id) violation from concurrent duplicate applies here.
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            throw new RuntimeException(Translator.toLocale("error.already_applied"));
        }

        sendCandidateConfirmationEmail(user, job);

        Long recruiterId = job.getRecruiter() != null ? job.getRecruiter().getId() : null;
        if (recruiterId != null) {
            User recruiter = userRepository.findById(recruiterId).orElse(null);
            if (recruiter != null) {
                // In-app notification only; custom HTML email is sent below to avoid duplicate emails.
                notificationService.sendNotification(
                        recruiter,
                        application,
                        Translator.toLocale("notification.new_candidate.title"),
                        Translator.toLocale("notification.new_candidate.desc", new Object[]{user.getFirstName(), job.getTitle()}),
                        "NEW_APPLICATION",
                        false
                );

                // Send email to recruiter only if email notifications are enabled
                if (recruiter.isEmailNotificationsEnabled() && recruiter.getEmail() != null) {
                    String recruiterSubject = Translator.toLocale("email.subject.new_candidate", new Object[]{job.getTitle()});
                    String recruiterBody = buildNewApplicationEmail(
                            recruiter.getFirstName() + " " + recruiter.getLastName(),
                            user.getFirstName() + " " + user.getLastName(),
                            job.getTitle()
                    );
                    emailService.sendEmail(recruiter.getEmail(), recruiterSubject, recruiterBody);
                }
            }
        }
    }

    private void applyWithBlindPassport(Job job, User user, BlindScreeningMode mode, ApplyJobRequest request) {
        if (blindCvRepository == null) {
            throw new IllegalStateException("Blind CV repository is not configured");
        }

        CandidateBlindCv activeBlindCv = blindCvRepository
                .findFirstByUserIdAndActiveTrueOrderByUpdatedAtDesc(user.getId())
                .orElseThrow(() -> new IllegalArgumentException(Translator.toLocale("error.blind_cv_required")));

        WorkAuthenticityProof verifiedProof = null;
        Long requestedProofId = request != null ? request.getAuthenticityProofId() : null;
        if (mode == BlindScreeningMode.BLIND_CV_WITH_VIVA) {
            if (requestedProofId == null) {
                throw new IllegalArgumentException(Translator.toLocale("error.viva_proof_required"));
            }
            verifiedProof = loadVerifiedProof(user.getId(), requestedProofId);
        } else if (requestedProofId != null && workProofRepository != null) {
            verifiedProof = loadVerifiedProof(user.getId(), requestedProofId);
        }

        String underlyingCvUrl = resolveUnderlyingCvUrl(user, activeBlindCv, request != null ? request.getCvId() : null);
        int slaDays = (job.getSlaDays() >= 3 && job.getSlaDays() <= 14) ? job.getSlaDays() : 7;
        String anonymousCode = generateAnonymousCode(job.getId());

        JobApplication application = new JobApplication();
        application.setJob(job);
        application.setApplicant(user);
        // Stored for post-SHORTLISTED unmasking; strictly hidden by Zero-Leak guards while unmaskedAt == null.
        application.setAppliedCvUrl(underlyingCvUrl);
        application.setStatus(JobApplicationStatus.BLIND_REVIEW);
        application.setBlind(true);
        application.setAnonymousCode(anonymousCode);
        application.setBlindCv(activeBlindCv);
        application.setAuthenticityProof(verifiedProof);
        application.setSlaDeadlineAt(LocalDateTime.now().plusDays(slaDays));
        application.setSlaReminderSent(false);

        try {
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            throw new RuntimeException(Translator.toLocale("error.already_applied"));
        }

        sendCandidateConfirmationEmail(user, job);
        notifyRecruiterZeroLeakBlindPassport(job, application);
    }

    private WorkAuthenticityProof loadVerifiedProof(Long userId, Long proofId) {
        if (workProofRepository == null) {
            throw new IllegalArgumentException(Translator.toLocale("error.viva_proof_invalid_or_incomplete"));
        }
        WorkAuthenticityProof proof = workProofRepository.findByIdAndUserId(proofId, userId)
                .orElseThrow(() -> new IllegalArgumentException(Translator.toLocale("error.viva_proof_invalid_or_incomplete")));
        if (proof.isPractice()) {
            throw new IllegalArgumentException(Translator.toLocale("error.viva_practice_not_applicable"));
        }
        if (proof.getStatus() != VivaProofStatus.COMPLETED) {
            throw new IllegalArgumentException(Translator.toLocale("error.viva_proof_invalid_or_incomplete"));
        }
        return proof;
    }

    private String resolveUnderlyingCvUrl(User user, CandidateBlindCv blindCv, String requestedCvId) {
        if (requestedCvId != null && !requestedCvId.isBlank() && user.getCvList() != null) {
            Optional<String> matched = user.getCvList().stream()
                    .filter(cv -> cv != null && requestedCvId.equals(cv.getId()) && cv.getUrl() != null && !cv.getUrl().isBlank())
                    .map(CvItem::getUrl)
                    .findFirst();
            if (matched.isPresent()) {
                return matched.get();
            }
        }
        if (blindCv.getSourceCvUrl() != null && !blindCv.getSourceCvUrl().isBlank()) {
            return blindCv.getSourceCvUrl();
        }
        if (user.getCvList() != null) {
            return user.getCvList().stream()
                    .filter(cv -> cv != null && Boolean.TRUE.equals(cv.getIsDefault()) && cv.getUrl() != null && !cv.getUrl().isBlank())
                    .map(CvItem::getUrl)
                    .findFirst()
                    .orElseGet(() -> user.getCvList().stream()
                            .filter(cv -> cv != null && cv.getUrl() != null && !cv.getUrl().isBlank())
                            .map(CvItem::getUrl)
                            .findFirst()
                            .orElse(null));
        }
        return null;
    }

    private String generateAnonymousCode(Long jobId) {
        for (int attempt = 0; attempt < 20; attempt++) {
            int value = SECURE_RANDOM.nextInt(0x1_000_000);
            String code = String.format("CAND-%06X", value);
            if (!applicationRepository.existsByJobIdAndAnonymousCode(jobId, code)) {
                return code;
            }
        }
        throw new IllegalStateException("Unable to generate unique anonymous code");
    }

    private void sendCandidateConfirmationEmail(User user, Job job) {
        if (user.isEmailNotificationsEnabled() && user.getEmail() != null) {
            String candidateSubject = Translator.toLocale("email.subject.apply_confirm");
            String candidateBody = buildSubmissionConfirmationEmail(
                    user.getFirstName() + " " + user.getLastName(),
                    job.getTitle(),
                    job.getCompany()
            );
            emailService.sendEmail(user.getEmail(), candidateSubject, candidateBody);
        }
    }

    private void notifyRecruiterZeroLeakBlindPassport(Job job, JobApplication application) {
        Long recruiterId = job.getRecruiter() != null ? job.getRecruiter().getId() : null;
        if (recruiterId == null) {
            return;
        }
        User recruiter = userRepository.findById(recruiterId).orElse(null);
        if (recruiter == null) {
            return;
        }
        String anonymousCode = application.getAnonymousCode() != null ? application.getAnonymousCode() : "";
        String jobTitle = job.getTitle() != null ? job.getTitle() : "";

        // Zero-Leak: ONLY anonymousCode and jobTitle are sent to the recruiter.
        notificationService.sendNotification(
                recruiter,
                application,
                Translator.toLocale("notification.new_blind_passport_candidate.title"),
                Translator.toLocale("notification.new_blind_passport_candidate.desc", new Object[]{anonymousCode, jobTitle}),
                "NEW_BLIND_APPLICATION",
                false
        );

        if (recruiter.isEmailNotificationsEnabled() && recruiter.getEmail() != null) {
            String subject = Translator.toLocale("email.subject.new_blind_candidate", new Object[]{jobTitle});
            String body = buildNewBlindApplicationEmail(
                    recruiter.getFirstName() + " " + recruiter.getLastName(),
                    anonymousCode,
                    jobTitle
            );
            emailService.sendEmail(recruiter.getEmail(), subject, body);
        }
    }

    private String buildSubmissionConfirmationEmail(String name, String jobTitle, String company) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{name}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.apply_confirm.body1", new Object[]{jobTitle, company}) +
                "  </p>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.apply_confirm.body2") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    private String buildNewApplicationEmail(String recruiterName, String candidateName, String jobTitle) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{recruiterName}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_candidate.body1", new Object[]{candidateName, jobTitle}) +
                "  </p>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_candidate.body2") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    private String buildNewBlindApplicationEmail(String recruiterName, String anonymousCode, String jobTitle) {
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>" + Translator.toLocale("email.common.greeting", new Object[]{recruiterName}) + "</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_blind_passport_candidate.body1", new Object[]{anonymousCode, jobTitle}) +
                "  </p>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + Translator.toLocale("email.new_blind_candidate.body2") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>" + Translator.toLocale("email.common.footer") + "</p>" +
                "</div>";
    }

    @Transactional(readOnly = true)
    public List<CandidateApplicationResponse> getMyApplications(Long applicantId, String status) {
        List<JobApplication> applications;

        if (status == null || status.isBlank()) {
            applications = applicationRepository.findByApplicantIdOrderByAppliedAtDesc(applicantId);
        } else {
            JobApplicationStatus enumStatus;
            try {
                enumStatus = JobApplicationStatus.valueOf(status.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new RuntimeException(Translator.toLocale("error.invalid_status", new Object[]{status}));
            }
            applications = applicationRepository.findByApplicantIdAndStatusOrderByAppliedAtDesc(applicantId, enumStatus);
        }

        return applications.stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    private CandidateApplicationResponse toResponse(JobApplication application) {
        User applicant = application.getApplicant();
        Job job = application.getJob();
        String applicantName = applicant.getFirstName() + " " + applicant.getLastName();
        WorkAuthenticityProof proof = application.getAuthenticityProof();
        VivaProofSummaryResponse vivaSummary = proof == null ? null : new VivaProofSummaryResponse(
                proof.getId(),
                proof.getArtifactType(),
                proof.getBlindTitle(),
                proof.getAuthenticityScore(),
                proof.getVerdict(),
                parseStringList(proof.getAuthenticityFlagsJson()),
                proof.getCompletedAt()
        );

        return new CandidateApplicationResponse(
                application.getId(),
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getCurrency(),
                job.getMode(),
                job.getType(),
                job.getExperience(),
                applicant.getId(),
                applicantName,
                applicant.getEmail(),
                application.getAppliedCvUrl(),
                application.getStatus().name(),
                application.getAppliedAt(),
                application.getAnonymousCode(),
                application.isBlind(),
                application.getSlaDeadlineAt(),
                application.getSlaOverdueAt(),
                application.getFirstRespondedAt(),
                application.getSlaMet(),
                application.getStatus() == JobApplicationStatus.OVERDUE,
                parseStringList(application.getRejectionTags()),
                application.getRejectionNote(),
                null,
                job.resolveEffectiveBlindScreeningMode(),
                application.getBlindCv() != null,
                vivaSummary
        );
    }

    private List<String> parseStringList(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = OBJECT_MAPPER.readValue(rawJson, STRING_LIST_TYPE);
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
}
