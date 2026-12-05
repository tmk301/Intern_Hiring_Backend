package com.internhiring.backend.service;

import com.internhiring.backend.dto.AdminJobRequest;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobChangeLogRepository;
import com.internhiring.backend.repository.JobFavoriteRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobAndModerationFixesTests {

    @Test
    void publicJobsQueryIsReadOnlyPaginatedAndNeverWritesExpiredJobs() {
        JobRepository jobRepository = mock(JobRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        JobService jobService = new JobService(jobRepository, userRepository);

        PageRequest pageable = PageRequest.of(0, 20);
        when(jobRepository.findAvailablePublicJobs(eq(JobStatus.APPROVED), any(LocalDate.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of()));

        Page<?> page = jobService.getAvailableJobs(pageable);

        assertThat(page.getContent()).isEmpty();
        verify(jobRepository, never()).saveAll(any());
    }

    @Test
    void adminCannotCreateJobWithPastDeadlineOrNonRecruiterUser() {
        JobRepository jobRepository = mock(JobRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        JobService jobService = new JobService(jobRepository, userRepository);

        AdminJobRequest pastDeadline = new AdminJobRequest(
                "Intern", "Acme", null, null, null, null, null, null, null, null, null,
                LocalDate.now().minusDays(1), "Desc");
        assertThatThrownBy(() -> jobService.createJob(pastDeadline))
                .isInstanceOf(IllegalArgumentException.class);

        User candidate = new User();
        candidate.setId(9L);
        candidate.setRole(Role.CANDIDATE);
        when(userRepository.findById(9L)).thenReturn(Optional.of(candidate));

        AdminJobRequest nonRecruiter = new AdminJobRequest(
                "Intern", "Acme", 9L, null, null, null, null, null, null, null, null,
                LocalDate.now().plusDays(5), "Desc");
        assertThatThrownBy(() -> jobService.createJob(nonRecruiter))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("RECRUITER");
    }

    @Test
    void extendingExpiredJobDeadlineUnhidesUnlessHiddenByModerator() {
        JobRepository jobRepository = mock(JobRepository.class);
        JobChangeLogRepository logRepository = mock(JobChangeLogRepository.class);
        CompanyRepository companyRepository = mock(CompanyRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        UserRepository userRepository = mock(UserRepository.class);
        RecruiterJobService service = new RecruiterJobService(
                jobRepository, logRepository, companyRepository, notificationService, userRepository);

        User recruiter = new User();
        recruiter.setId(5L);
        recruiter.setEmail("rec@example.com");
        recruiter.setTrusted(true);

        Company company = new Company();
        company.setCompanyDisplayName("Acme");
        company.setBillingAddress("123 Le Loi");

        Job autoHiddenJob = new Job();
        autoHiddenJob.setId(1L);
        autoHiddenJob.setRecruiter(recruiter);
        autoHiddenJob.setStatus(JobStatus.APPROVED);
        autoHiddenJob.setHidden(true);
        autoHiddenJob.setHiddenByModerator(false);
        autoHiddenJob.setApplicationDeadline(LocalDate.now().minusDays(2));

        when(jobRepository.findByIdAndRecruiterIdAndDeletedAtIsNull(1L, 5L)).thenReturn(Optional.of(autoHiddenJob));
        when(companyRepository.findByRecruiterId(5L)).thenReturn(Optional.of(company));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        RecruiterJobRequest extendReq = new RecruiterJobRequest(
                "Backend Intern", "Acme", null, "123 Le Loi", "INTERN",
                null, null, null, null, LocalDate.now().plusDays(10), "Description");

        var updated = service.updateJob(recruiter, 1L, extendReq);
        assertThat(updated.hidden()).isFalse();
    }

    @Test
    void recruiterCanRestoreOwnTrashedJob() {
        JobRepository jobRepository = mock(JobRepository.class);
        RecruiterJobService service = new RecruiterJobService(jobRepository, null, null, null, null);

        User recruiter = new User();
        recruiter.setId(5L);

        Job trashed = new Job();
        trashed.setId(12L);
        trashed.setRecruiter(recruiter);
        trashed.setDeletedAt(LocalDateTime.now().minusDays(1));

        when(jobRepository.findByIdAndRecruiterId(12L, 5L)).thenReturn(Optional.of(trashed));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        var restored = service.restoreJob(recruiter, 12L);
        assertThat(restored.deletedAt()).isNull();
    }

    @Test
    void applyToExpiredJobHidesInIndependentTransaction() {
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        JobService jobService = mock(JobService.class);
        NotificationService notificationService = mock(NotificationService.class);
        EmailService emailService = mock(EmailService.class);

        JobApplicationService service = new JobApplicationService(
                appRepo, userRepo, jobRepo, jobService, notificationService, emailService);

        User candidate = new User();
        candidate.setId(2L);
        CvItem cv = new CvItem();
        cv.setId("cv-1");
        cv.setUrl("https://example.com/cv.pdf");
        candidate.setCvList(List.of(cv));

        Job expiredJob = new Job();
        expiredJob.setId(99L);
        expiredJob.setStatus(JobStatus.APPROVED);
        expiredJob.setHidden(false);
        expiredJob.setApplicationDeadline(LocalDate.now().minusDays(1));

        ApplyJobRequest req = new ApplyJobRequest();
        req.setCvId("cv-1");

        when(appRepo.existsByJobIdAndApplicantId(99L, 2L)).thenReturn(false);
        when(userRepo.findById(2L)).thenReturn(Optional.of(candidate));
        when(jobRepo.findById(99L)).thenReturn(Optional.of(expiredJob));

        assertThatThrownBy(() -> service.applyForJob(99L, 2L, req))
                .isInstanceOf(RuntimeException.class);

        verify(jobService).hideExpiredJobInNewTransaction(99L);
        verify(jobRepo, never()).save(any());
    }

    @Test
    void moderationApproveHandlesNullRecruiterAndRejectRevokesTrusted() {
        JobRepository jobRepo = mock(JobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        NotificationService notificationService = mock(NotificationService.class);
        ModerationService moderationService = new ModerationService(jobRepo, userRepo, notificationService);

        Job orphanJob = new Job();
        orphanJob.setId(1L);
        orphanJob.setTitle("Admin Job");
        orphanJob.setStatus(JobStatus.PENDING);
        orphanJob.setRecruiter(null);

        when(jobRepo.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(orphanJob));
        when(jobRepo.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(moderationService.approveJob(1L).status()).isEqualTo("APPROVED");

        User trustedRecruiter = new User();
        trustedRecruiter.setId(7L);
        trustedRecruiter.setTrusted(true);

        Job badJob = new Job();
        badJob.setId(2L);
        badJob.setTitle("Bad Job");
        badJob.setStatus(JobStatus.PENDING);
        badJob.setRecruiter(trustedRecruiter);

        when(jobRepo.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(badJob));
        when(userRepo.findById(7L)).thenReturn(Optional.of(trustedRecruiter));

        moderationService.rejectJob(2L);

        assertThat(trustedRecruiter.isTrusted()).isFalse();
        verify(userRepo).save(trustedRecruiter);
    }

    @Test
    void favoriteRemoveOnlyDecrementsWhenRowActuallyDeleted() {
        JobFavoriteRepository favRepo = mock(JobFavoriteRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobService jobService = mock(JobService.class);
        JobFavoriteService service = new JobFavoriteService(favRepo, jobRepo, userRepo, jobService);

        Job job = new Job();
        job.setId(4L);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);

        when(jobRepo.findByIdForUpdate(4L)).thenReturn(Optional.of(job));
        when(jobRepo.findByIdAndDeletedAtIsNull(4L)).thenReturn(Optional.of(job));
        when(favRepo.deleteByJobIdAndCandidateId(4L, 10L)).thenReturn(0);

        service.removeFavorite(4L, 10L);

        verify(jobRepo, never()).decrementFavoriteCount(4L);
    }
}
