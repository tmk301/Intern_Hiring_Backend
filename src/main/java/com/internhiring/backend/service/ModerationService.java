package com.internhiring.backend.service;

import com.internhiring.backend.dto.ModeratorJobResponse;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.internhiring.backend.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ModerationService {

    private static final JobStatus STATUS_PENDING_REVIEW = JobStatus.PENDING;

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public List<ModeratorJobResponse> getPendingJobs() {
        return jobRepository
                .findByStatusAndDeletedAtIsNullOrderByCreatedAtDesc(STATUS_PENDING_REVIEW)
                .stream()
                .map(ModeratorJobResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ModeratorJobResponse getJobDetail(Long jobId) {
        Job job = findActiveJob(jobId);
        return ModeratorJobResponse.from(job);
    }

    @Transactional
    public ModeratorJobResponse approveJob(Long jobId) {
        Job job = findActiveJob(jobId);

        if (!STATUS_PENDING_REVIEW.equals(job.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chỉ có thể duyệt JD đang chờ duyệt");
        }

        job.setStatus(JobStatus.APPROVED);
        job.setUpdatedAt(LocalDateTime.now());

        Job savedJob = jobRepository.save(job);
        notifyRecruiter(savedJob, "JD đã được duyệt",
                "Tin tuyển dụng \"" + savedJob.getTitle() + "\" đã được duyệt và hiển thị với ứng viên.",
                "JOB_APPROVED");

        Long recruiterId = savedJob.getRecruiter().getId();
        
        long approvedCount = jobRepository.countByRecruiterIdAndStatus(recruiterId, JobStatus.APPROVED);
        
        //Có thể tùy chỉnh.
        if (approvedCount >= 5) {
            userRepository.findById(recruiterId).ifPresent(recruiter -> {
                if (recruiter.isTrusted() == false) {
                    recruiter.setTrusted(true);
                    userRepository.save(recruiter);
                }
            });
        }

        return ModeratorJobResponse.from(savedJob);
    }

    @Transactional
    public ModeratorJobResponse rejectJob(Long jobId) {
        Job job = findActiveJob(jobId);

        if (!STATUS_PENDING_REVIEW.equals(job.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Chỉ có thể từ chối JD đang chờ duyệt");
        }

        job.setStatus(JobStatus.REJECTED);
        job.setUpdatedAt(LocalDateTime.now());

        Job savedJob = jobRepository.save(job);
        notifyRecruiter(savedJob, "JD đã bị từ chối",
                "Tin tuyển dụng \"" + savedJob.getTitle() + "\" chưa được duyệt. Vui lòng kiểm tra và chỉnh sửa nội dung.",
                "JOB_REJECTED");
        return ModeratorJobResponse.from(savedJob);
    }

    private void notifyRecruiter(Job job, String title, String message, String type) {
        User recruiter = job.getRecruiter();
        if (recruiter != null) {
            notificationService.sendJobNotification(recruiter, job, title, message, type);
        }
    }

    private Job findActiveJob(Long jobId) {
        return jobRepository.findByIdAndDeletedAtIsNull(jobId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy JD"));
    }
}
