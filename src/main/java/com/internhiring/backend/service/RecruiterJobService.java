package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RecruiterJobService {

    private final JobRepository jobRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public List<RecruiterJobResponse> listJobs(User recruiter) {
        return jobRepository.findByRecruiterIdAndDeletedAtIsNullOrderByCreatedAtDesc(recruiter.getId())
                .stream()
                .map(RecruiterJobResponse::from)
                .toList();
    }

    @Transactional
    public RecruiterJobResponse createJob(User recruiter, RecruiterJobRequest request) {
        Job job = new Job();
        job.setRecruiter(recruiter);
        applyRequest(job, recruiter, request);
        String contentToCheck = job.getTitle() + " " + job.getDescription();

       if (containsBlacklistedKeywords(contentToCheck)) {
            job.setStatus(JobStatus.PENDING);
        } else if (recruiter.isTrusted() == true && recruiter.isTrusted()) {
            job.setStatus(JobStatus.APPROVED);
        } else {
            job.setStatus(JobStatus.PENDING);
        }

        job.setHidden(false);
        job.setDeletedAt(null);

        Job savedJob = jobRepository.save(job);
        notifyJobCreated(recruiter, savedJob);
        return RecruiterJobResponse.from(savedJob);
    }

    private void notifyJobCreated(User recruiter, Job job) {
        if (JobStatus.APPROVED.equals(job.getStatus())) {
            notificationService.sendJobNotification(
                    recruiter,
                    job,
                    "JD đã được đăng",
                    "Tin tuyển dụng \"" + job.getTitle() + "\" đã được duyệt tự động và hiển thị với ứng viên.",
                    "JOB_APPROVED"
            );
            return;
        }

        notificationService.sendJobNotification(
                recruiter,
                job,
                "JD đang chờ duyệt",
                "Tin tuyển dụng \"" + job.getTitle() + "\" đã được gửi và đang chờ Admin/Moderator duyệt.",
                "JOB_PENDING_REVIEW"
        );

        userRepository.findByRoleIn(List.of(Role.ADMIN, Role.MODERATOR)).forEach(reviewer ->
                notificationService.sendJobNotification(
                        reviewer,
                        job,
                        "Có JD mới chờ duyệt",
                        recruiter.getEmail() + " vừa đăng JD \"" + job.getTitle() + "\".",
                        "JOB_REVIEW_REQUEST"
                )
        );
    }

    //Xử lý blacklist từ khóa trong title, description
    private static final Pattern BLACKLIST_PATTERN = Pattern.compile(
        "(?i)(cá độ|đa cấp|cọc tiền|nạp tiền|tài xỉu|cờ bạc|lừa đảo|tín dụng đen)"
    );

    private boolean containsBlacklistedKeywords(String text) {
        if (text == null || text.isBlank()) return false;
        return BLACKLIST_PATTERN.matcher(text).find();
    }

    @Transactional
    public RecruiterJobResponse updateHidden(User recruiter, Long id, boolean hidden) {
        Job job = findOwnJob(recruiter, id);
        job.setHidden(hidden);
        job.setDeletedAt(null);
        return RecruiterJobResponse.from(jobRepository.save(job));
    }

    @Transactional
    public void trashJob(User recruiter, Long id) {
        Job job = findOwnJob(recruiter, id);
        job.setDeletedAt(LocalDateTime.now());
        jobRepository.save(job);
    }

    private Job findOwnJob(User recruiter, Long id) {
        return jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(id, recruiter.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
    }

    private void applyRequest(Job job, User recruiter, RecruiterJobRequest request) {
        job.setTitle(request.title().trim());
        job.setCompany(trimToNull(request.company()));
        job.setEmployerName(firstPresent(trimToNull(request.employerName()), fullName(recruiter)));
        job.setEmployerEmail(recruiter.getEmail());
        job.setLocation(trimToNull(request.location()));
        job.setType(trimToNull(request.type()));
        job.setSalary(trimToNull(request.salary()));
        job.setDescription(trimToNull(request.description()));
    }

    private String fullName(User user) {
        return String.join(" ",
                firstPresent(user.getLastName(), ""),
                firstPresent(user.getFirstName(), "")).trim();
    }

    private String firstPresent(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
