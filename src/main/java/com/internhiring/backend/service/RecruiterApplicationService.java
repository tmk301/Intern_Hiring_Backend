package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.dto.RecruiterApplicationResponse;
import com.internhiring.backend.dto.RecruiterApplicationReviewRequest;
import com.internhiring.backend.entity.RecruiterApplication;
import com.internhiring.backend.entity.RecruiterApplicationStatus;
import com.internhiring.backend.entity.RecruiterFormField;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.dto.CandidateApplicationResponse;
import com.internhiring.backend.entity.JobApplicationStatus;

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
    private final JobApplicationRepository applicationRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;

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
        application.setReviewNote(request.reviewNote());
        application.setReviewedBy(reviewer);
        application.setReviewedAt(LocalDateTime.now());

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
            String validationRegex = field.getValidationRegex();
            if (!value.isBlank() && validationRegex != null && !validationRegex.isBlank() && !value.matches(validationRegex)) {
                throw new IllegalArgumentException("Invalid format for field: " + field.getName());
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

    // // Duyet CV
    // Lấy danh sách CV ứng tuyển của 1 Job
    public List<CandidateApplicationResponse> getApplicationsForJob(Long jobId, Long recruiterId) {

        // String jobTitle = "Vị trí ID: " + jobId;

        List<JobApplication> applications = applicationRepository.findByJobId(jobId);

        return applications.stream()
                .map(this::toCandidateApplicationResponse)
                .collect(Collectors.toList());
    }

    private CandidateApplicationResponse toCandidateApplicationResponse(JobApplication app) {
        User applicant = app.getApplicant();
        String applicantName = applicant != null ? applicant.getFirstName() + " " + applicant.getLastName() : "Unknown";
        String applicantEmail = applicant != null ? applicant.getEmail() : "Unknown";
        Job job = app.getJob();

        return new CandidateApplicationResponse(
                app.getId(),
                job.getId(),
                job.getTitle(),
                job.getCompany(),
                job.getLocation(),
                job.getSalary(),
                job.getType(),
                applicant == null ? null : applicant.getId(),
                applicantName,
                applicantEmail,
                app.getAppliedCvUrl(),
                app.getStatus().name(),
                app.getAppliedAt()
        );
    }

    @Transactional
    public void updateApplicationStatus(Long jobId, Long applicationId, String status, Long recruiterId) {
        JobApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy hồ sơ ứng tuyển."));

        if (!application.getJob().getId().equals(jobId)) {
            throw new RuntimeException("Hồ sơ không khớp với công việc này.");
        }

        JobApplicationStatus enumStatus;
        try {
            enumStatus = JobApplicationStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Trạng thái không hợp lệ: " + status);
        }

        application.setStatus(enumStatus); 
        applicationRepository.save(application);

        String title = (enumStatus == JobApplicationStatus.ACCEPTED) ? "Hồ sơ đã được duyệt " : "Kết quả ứng tuyển";
        String message = (enumStatus == JobApplicationStatus.ACCEPTED) 
            ? "Tuyệt vời! CV của bạn đã được Nhà tuyển dụng chấp nhận." 
            : "Rất tiếc, CV của bạn chưa phù hợp với vị trí này.";
        
        notificationService.sendNotification(
            application.getApplicant(),
            application,
            title, 
            message, 
            "APPLICATION_" + enumStatus.name()
        );

        User applicant = application.getApplicant();
        if (applicant != null && applicant.getEmail() != null) {
            String emailSubject = "[InternHiring] " + title;
            String emailBody = buildApplicationResultEmail(
                    applicant.getFirstName() + " " + applicant.getLastName(),
                    application.getJob().getTitle(),
                    enumStatus
            );
        emailService.sendEmail(applicant.getEmail(), emailSubject, emailBody);
        }
    }

    private String buildApplicationResultEmail(String name, String jobTitle, JobApplicationStatus status) {
        boolean isAccepted = (status == JobApplicationStatus.ACCEPTED);
        String statusColor = isAccepted ? "#22c55e" : "#ef4444";
        String statusText = isAccepted ? "ĐƯỢC CHẤP NHẬN" : "CHƯA PHÙ HỢP";
        
        return "<div style='font-family: Arial, sans-serif; max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #e2e8f0; border-radius: 12px;'>" +
                "  <h2 style='color: #0f172a;'>Xin chào " + name + ",</h2>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    Cảm ơn bạn đã quan tâm và nộp đơn ứng tuyển vào nền tảng của chúng tôi. Nhà tuyển dụng đã xem xét hồ sơ của bạn cho vị trí: " +
                "    <strong style='color: #0284c7;'>" + jobTitle + "</strong>." +
                "  </p>" +
                "  <div style='margin: 25px 0; padding: 15px; background-color: #f8fafc; border-left: 5px solid " + statusColor + ";'>" +
                "    <p style='margin: 0; font-size: 14px; color: #475569;'>Trạng thái hồ sơ:</p>" +
                "    <h3 style='margin: 5px 0 0 0; color: " + statusColor + "; font-size: 18px;'>" + statusText + "</h3>" +
                "  </div>" +
                "  <p style='color: #334155; font-size: 15px; line-height: 1.6;'>" +
                "    " + (isAccepted ? "Nhà tuyển dụng sẽ sớm chủ động liên hệ với bạn qua số điện thoại hoặc email này để trao đổi lịch phỏng vấn chi tiết. Bạn hãy chú ý điện thoại nhé!" 
                                    : "Dù chưa có cơ hội đồng hành cùng nhau lần này, thông tin của bạn đã được lưu lại hệ thống. Chúc bạn sẽ sớm tìm được một cơ hội thực tập phù hợp nhất trong tương lai.") +
                "  </p>" +
                "  <hr style='border: none; border-top: 1px solid #e2e8f0; margin: 25px 0;'>" +
                "  <p style='font-size: 12px; color: #94a3b8; text-align: center;'>Đây là email tự động từ hệ thống hỗ trợ tuyển dụng thực tập InternHiring.</p>" +
                "</div>";
    }
}
