package com.internhiring.backend.service;

import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.entity.JobApplicationStatus;
 

@Service
@RequiredArgsConstructor
public class JobApplicationService {

    private final JobApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final NotificationService notificationService;

    @Transactional
    public void applyForJob(Long jobId, Long applicantId, ApplyJobRequest request) {

        if (applicationRepository.existsByJobIdAndApplicantId(jobId, applicantId)) {
            throw new RuntimeException("Bạn đã nộp đơn cho công việc này rồi.");
        }

        User user = userRepository.findById(applicantId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy thông tin ứng viên."));

        if (user.getCvList() == null || user.getCvList().isEmpty()) {
            throw new RuntimeException("Hồ sơ của bạn chưa có CV nào.");
        }

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new RuntimeException("Không tìm thấy công việc."));

        String verifiedCvUrl = user.getCvList().stream()
                .filter(cv -> cv.getId().equals(request.getCvId()))
                .map(CvItem::getUrl)
                .findFirst()
                .orElseThrow(() -> new RuntimeException("CV không hợp lệ hoặc bạn không có quyền truy cập CV này."));

        JobApplication application = new JobApplication();
        application.setJob(job);
        application.setApplicant(user);
        application.setAppliedCvUrl(verifiedCvUrl);
        application.setStatus(JobApplicationStatus.PENDING);

        applicationRepository.save(application);

        Long recruiterId = job.getRecruiter().getId();
        if (recruiterId != null) {
            User recruiter = userRepository.findById(recruiterId).orElse(null);
            if (recruiter != null) {
                notificationService.sendNotification(
                    recruiter,
                    application,
                    "Có ứng viên mới!",
                    "Ứng viên " + user.getFirstName() + " vừa nộp CV vào vị trí: " + job.getTitle(),
                    "NEW_APPLICATION"
                );
            }
        }
    }
}