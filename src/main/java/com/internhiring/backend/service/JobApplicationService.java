package com.internhiring.backend.service;

import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.util.Translator;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
 

@Service
@RequiredArgsConstructor
public class JobApplicationService {

    private final JobApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final JobService jobService;
    private final NotificationService notificationService;
    private final EmailService emailService;

    @Transactional
    public void applyForJob(Long jobId, Long applicantId, ApplyJobRequest request) {

        if (applicationRepository.existsByJobIdAndApplicantId(jobId, applicantId)) {
            throw new RuntimeException(Translator.toLocale("error.already_applied"));
        }

        User user = userRepository.findById(applicantId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.candidate_not_found")));

        if (user.getCvList() == null || user.getCvList().isEmpty()) {
            throw new RuntimeException(Translator.toLocale("error.no_cv"));
        }

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.job_not_found")));

        if (job.getDeletedAt() != null || job.isHidden() || job.getStatus() != JobStatus.APPROVED) {
            throw new RuntimeException(Translator.toLocale("error.job_closed"));
        }

        if (job.getApplicationDeadline() != null && job.getApplicationDeadline().isBefore(LocalDate.now())) {
            jobService.hideExpiredJobInNewTransaction(job.getId());
            throw new RuntimeException(Translator.toLocale("error.job_expired"));
        }

        String verifiedCvUrl = user.getCvList().stream()
                .filter(cv -> cv.getId().equals(request.getCvId()))
                .map(CvItem::getUrl)
                .findFirst()
                .orElseThrow(() -> new RuntimeException(Translator.toLocale("error.invalid_cv")));

        JobApplication application = new JobApplication();
        application.setJob(job);
        application.setApplicant(user);
        application.setAppliedCvUrl(verifiedCvUrl);
        application.setStatus(JobApplicationStatus.PENDING);

        try {
            // saveAndFlush surfaces the unique (job_id, applicant_id) violation from concurrent duplicate applies here.
            applicationRepository.saveAndFlush(application);
        } catch (DataIntegrityViolationException e) {
            throw new RuntimeException(Translator.toLocale("error.already_applied"));
        }

        // Send confirmation email to candidate only if email notifications are enabled
        if (user.isEmailNotificationsEnabled() && user.getEmail() != null) {
            String candidateSubject = Translator.toLocale("email.subject.apply_confirm");
            String candidateBody = buildSubmissionConfirmationEmail(
                    user.getFirstName() + " " + user.getLastName(),
                    job.getTitle(),
                    job.getCompany()
            );
            emailService.sendEmail(user.getEmail(), candidateSubject, candidateBody);
        }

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
                application.getAppliedAt()
        );
    }
}
