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

        String jobTitle = "Vị trí ID: " + jobId;

        List<JobApplication> applications = applicationRepository.findByJobId(jobId);

        return applications.stream().map(app -> {
            User applicant = app.getApplicant();
            String applicantName = (applicant != null) ? applicant.getFirstName() + " " + applicant.getLastName() : "Unknown";
            String applicantEmail = (applicant != null) ? applicant.getEmail() : "Unknown";

            return new CandidateApplicationResponse(
                    app.getId(),
                    app.getJob().getId(),
                    jobTitle,
                    app.getApplicant().getId(),
                    applicantName,
                    applicantEmail,
                    app.getAppliedCvUrl(),
                    app.getStatus().name(),
                    app.getAppliedAt()
            );
        }).collect(Collectors.toList());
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
        String statusText = isAccepted ? "DUOC CHAP NHAN" : "CHUA PHU HOP";
        String safeName = escapeHtml(name == null || name.isBlank() ? "ban" : name);
        String safeJobTitle = escapeHtml(jobTitle == null || jobTitle.isBlank() ? "vi tri da ung tuyen" : jobTitle);

        return "<p style='margin:0 0 14px;'>Xin chao " + safeName + ",</p>" +
                "<p style='margin:0 0 16px;'>Cam on ban da quan tam va nop don ung tuyen. Nha tuyen dung da xem xet ho so cua ban cho vi tri " +
                "<strong style='color:#0284c7;'>" + safeJobTitle + "</strong>.</p>" +
                "<div style='margin:24px 0;padding:15px;background-color:#f8fafc;border-left:5px solid " + statusColor + ";'>" +
                "  <p style='margin:0;font-size:14px;color:#475569;'>Trang thai ho so:</p>" +
                "  <h3 style='margin:5px 0 0;color:" + statusColor + ";font-size:18px;'>" + statusText + "</h3>" +
                "</div>" +
                "<p style='margin:0;'>" +
                (isAccepted
                        ? "Nha tuyen dung se som chu dong lien he voi ban qua so dien thoai hoac email nay de trao doi lich phong van chi tiet."
                        : "Du chua phu hop voi vi tri nay, thong tin cua ban da duoc luu lai tren he thong. Chuc ban som tim duoc co hoi thuc tap phu hop.") +
                "</p>";
    }

    private String escapeHtml(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#039;");
    }
}
