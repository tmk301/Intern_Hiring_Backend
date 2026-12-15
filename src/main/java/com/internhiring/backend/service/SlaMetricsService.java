package com.internhiring.backend.service;

import com.internhiring.backend.dto.RecruiterSlaStatusResponse;
import com.internhiring.backend.dto.SlaMetricsResponse;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.exception.ResourceNotFoundException;
import com.internhiring.backend.exception.SlaPostingBlockedException;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.util.Translator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SlaMetricsService {

    private static final List<JobApplicationStatus> ACTIVE_SLA_STATUSES = List.of(
            JobApplicationStatus.PENDING,
            JobApplicationStatus.BLIND_REVIEW
    );

    private final CompanyRepository companyRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final SiteConfigService siteConfigService;

    public static SlaMetricsResponse toCompanySlaMetrics(Company company) {
        if (company == null) {
            return null;
        }
        int totalEvaluated = company.getSlaTotalEvaluated();
        int onTimeCount = company.getSlaOnTimeCount();
        Double onTimeRatePercent = totalEvaluated == 0
                ? null
                : round1((onTimeCount * 100.0) / totalEvaluated);
        Double avgResponseHours = company.getAvgResponseHours() == null
                ? null
                : round1(company.getAvgResponseHours());

        return new SlaMetricsResponse(
                onTimeRatePercent,
                avgResponseHours,
                totalEvaluated,
                onTimeCount,
                company.getSlaOverdueActiveCount(),
                company.isPostingBlockedBySla(),
                null,
                null
        );
    }

    public static SlaMetricsResponse toJobSlaMetrics(Job job, Company company) {
        if (job == null) {
            return toCompanySlaMetrics(company);
        }
        if (company == null) {
            return new SlaMetricsResponse(
                    null,
                    null,
                    0,
                    0,
                    0,
                    false,
                    job.getSlaDays(),
                    job.isBlindModeEnabled()
            );
        }
        int totalEvaluated = company.getSlaTotalEvaluated();
        int onTimeCount = company.getSlaOnTimeCount();
        Double onTimeRatePercent = totalEvaluated == 0
                ? null
                : round1((onTimeCount * 100.0) / totalEvaluated);
        Double avgResponseHours = company.getAvgResponseHours() == null
                ? null
                : round1(company.getAvgResponseHours());

        return new SlaMetricsResponse(
                onTimeRatePercent,
                avgResponseHours,
                totalEvaluated,
                onTimeCount,
                company.getSlaOverdueActiveCount(),
                company.isPostingBlockedBySla(),
                job.getSlaDays(),
                job.isBlindModeEnabled()
        );
    }

    public int getBlockThreshold() {
        return siteConfigService != null
                ? siteConfigService.getSlaBlockThreshold()
                : SiteConfigService.DEFAULT_SLA_BLOCK_THRESHOLD;
    }

    @Transactional
    public void recordFirstResponse(
            Long recruiterId,
            JobApplication application,
            JobApplicationStatus previousStatus,
            LocalDateTime respondedAt) {
        if (application == null || application.getFirstRespondedAt() != null) {
            return;
        }

        LocalDateTime effectiveRespondedAt = respondedAt != null ? respondedAt : LocalDateTime.now();
        application.setFirstRespondedAt(effectiveRespondedAt);

        Double responseHours = application.getAppliedAt() != null
                ? Math.max(0.0, Duration.between(application.getAppliedAt(), effectiveRespondedAt).toSeconds() / 3600.0)
                : null;

        if (previousStatus == JobApplicationStatus.OVERDUE) {
            Company company = lockCompany(recruiterId);
            if (company != null) {
                company.setSlaOverdueActiveCount(Math.max(0, company.getSlaOverdueActiveCount() - 1));
                company.setPostingBlockedBySla(company.getSlaOverdueActiveCount() >= getBlockThreshold());
                updateAverageResponseHours(company, responseHours);
                companyRepository.save(company);
            }
            return;
        }

        if ((previousStatus == JobApplicationStatus.PENDING || previousStatus == JobApplicationStatus.BLIND_REVIEW)
                && application.getSlaDeadlineAt() != null) {
            boolean onTime = !effectiveRespondedAt.isAfter(application.getSlaDeadlineAt());
            application.setSlaMet(onTime);

            Company company = lockCompany(recruiterId);
            if (company != null) {
                company.setSlaTotalEvaluated(company.getSlaTotalEvaluated() + 1);
                if (onTime) {
                    company.setSlaOnTimeCount(company.getSlaOnTimeCount() + 1);
                }
                updateAverageResponseHours(company, responseHours);
                companyRepository.save(company);
            }
        }
    }

    @Transactional
    public boolean recordOverdueTransition(Long recruiterId) {
        Company company = lockCompany(recruiterId);
        if (company == null) {
            return false;
        }

        boolean wasBlocked = company.isPostingBlockedBySla();
        company.setSlaTotalEvaluated(company.getSlaTotalEvaluated() + 1);
        company.setSlaOverdueActiveCount(company.getSlaOverdueActiveCount() + 1);
        boolean nowBlocked = company.getSlaOverdueActiveCount() >= getBlockThreshold();
        company.setPostingBlockedBySla(nowBlocked);
        companyRepository.save(company);
        return !wasBlocked && nowBlocked;
    }

    @Transactional
    public void recordOverdueGraceExpired(Long recruiterId) {
        Company company = lockCompany(recruiterId);
        if (company == null) {
            return;
        }

        company.setSlaOverdueActiveCount(Math.max(0, company.getSlaOverdueActiveCount() - 1));
        company.setPostingBlockedBySla(company.getSlaOverdueActiveCount() >= getBlockThreshold());
        companyRepository.save(company);
    }

    @Transactional(readOnly = true)
    public void assertPostingNotBlocked(Long recruiterId, Company company) {
        if (company == null || !company.isPostingBlockedBySla()) {
            return;
        }
        int threshold = getBlockThreshold();
        if (company.getSlaOverdueActiveCount() < threshold) {
            return;
        }
        List<Long> overdueJobIds = jobApplicationRepository.findDistinctJobIdsByRecruiterIdAndStatus(
                recruiterId,
                JobApplicationStatus.OVERDUE
        );
        throw new SlaPostingBlockedException(
                Translator.toLocale("error.sla_posting_blocked", new Object[]{company.getSlaOverdueActiveCount()}),
                overdueJobIds,
                company.getSlaOverdueActiveCount(),
                threshold
        );
    }

    @Transactional(readOnly = true)
    public RecruiterSlaStatusResponse getRecruiterSlaStatus(Long recruiterId) {
        Company company = companyRepository.findByRecruiterId(recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException("Company profile not found"));

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = now.plusHours(24);
        int threshold = getBlockThreshold();

        long pendingCount = jobApplicationRepository.countByJobRecruiterIdAndStatusIn(
                recruiterId, ACTIVE_SLA_STATUSES);
        long dueSoonCount = jobApplicationRepository.countDueSoonByRecruiterId(
                recruiterId, ACTIVE_SLA_STATUSES, now, cutoff);
        long overdueCount = jobApplicationRepository.countByJobRecruiterIdAndStatus(
                recruiterId, JobApplicationStatus.OVERDUE);
        List<RecruiterSlaStatusResponse.OverdueJobSummary> overdueJobs = jobApplicationRepository
                .findOverdueJobSummariesByRecruiterId(recruiterId, JobApplicationStatus.OVERDUE)
                .stream()
                .map(projection -> new RecruiterSlaStatusResponse.OverdueJobSummary(
                        projection.getJobId(),
                        projection.getJobTitle(),
                        projection.getOverdueCount()
                ))
                .toList();

        return new RecruiterSlaStatusResponse(
                toCompanySlaMetrics(company),
                threshold,
                company.isPostingBlockedBySla(),
                pendingCount,
                dueSoonCount,
                overdueCount,
                overdueJobs
        );
    }

    private Company lockCompany(Long recruiterId) {
        if (recruiterId == null) {
            return null;
        }
        return companyRepository.findByRecruiterIdForUpdate(recruiterId).orElse(null);
    }

    private void updateAverageResponseHours(Company company, Double responseHours) {
        if (responseHours == null) {
            return;
        }
        int previousCount = company.getAvgResponseHours() == null
                ? 0
                : Math.max(0, company.getSlaRespondedCount());
        double previousAvg = company.getAvgResponseHours() == null ? 0.0 : company.getAvgResponseHours();
        int newCount = previousCount + 1;
        double newAvg = ((previousAvg * previousCount) + responseHours) / newCount;
        company.setSlaRespondedCount(newCount);
        company.setAvgResponseHours(newAvg);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
