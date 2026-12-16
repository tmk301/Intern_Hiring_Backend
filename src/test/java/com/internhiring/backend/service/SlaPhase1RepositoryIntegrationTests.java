package com.internhiring.backend.service;

import com.internhiring.backend.entity.CategoryKey;
import com.internhiring.backend.entity.CategoryOption;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CategoryOptionRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SlaPhase1RepositoryIntegrationTests {

    private static final List<JobApplicationStatus> ACTIVE_SLA_STATUSES = List.of(
            JobApplicationStatus.PENDING,
            JobApplicationStatus.BLIND_REVIEW
    );

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobApplicationRepository jobApplicationRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryOptionRepository categoryOptionRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void companyRepositoryFindByRecruiterIdInAndFindByRecruiterIdForUpdate() {
        User rec1 = saveUser("rec1", Role.RECRUITER);
        User rec2 = saveUser("rec2", Role.RECRUITER);
        User rec3 = saveUser("rec3", Role.RECRUITER);

        Company c1 = saveCompany(rec1, "TAX-001", 10, 8, 1, 9, 14.5, false);
        saveCompany(rec2, "TAX-002", 5, 2, 3, 2, 48.0, true);
        Company c3 = saveCompany(rec3, "TAX-003", 0, 0, 0, 0, null, false);

        flushAndClear();

        List<Company> batch = companyRepository.findByRecruiterIdIn(List.of(rec1.getId(), rec3.getId()));
        assertThat(batch)
                .extracting(Company::getId)
                .containsExactlyInAnyOrder(c1.getId(), c3.getId());

        Optional<Company> locked = companyRepository.findByRecruiterIdForUpdate(rec1.getId());
        assertThat(locked).isPresent();
        assertThat(locked.get().getId()).isEqualTo(c1.getId());
        assertThat(locked.get().getSlaTotalEvaluated()).isEqualTo(10);
        assertThat(locked.get().getSlaOnTimeCount()).isEqualTo(8);
        assertThat(locked.get().getSlaOverdueActiveCount()).isEqualTo(1);
        assertThat(locked.get().getSlaRespondedCount()).isEqualTo(9);
        assertThat(locked.get().getAvgResponseHours()).isEqualTo(14.5);
        assertThat(locked.get().isPostingBlockedBySla()).isFalse();

        assertThat(companyRepository.findByRecruiterIdForUpdate(-99999L)).isEmpty();
    }

    @Test
    void findApplicationsNeedingSlaReminderFiltersBoundariesAndOrdersByRecruiterAscIdAsc() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 1, 12, 0, 0);
        LocalDateTime cutoff = now.plusHours(24);

        User recA = saveUser("rem_recA", Role.RECRUITER);
        User recB = saveUser("rem_recB", Role.RECRUITER);
        assertThat(recA.getId()).isLessThan(recB.getId());

        Job jobA = saveJob(recA, "Job A", 7, false);
        Job jobB = saveJob(recB, "Job B", 5, true);

        // Insert recB's matching app BEFORE recA's apps so appId order differs from recruiterId ASC order.
        JobApplication recBMatch = saveApplication(jobB, saveUser("rem_c1", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.plusHours(12), null, false);
        JobApplication recAMatchExactCutoff = saveApplication(jobA, saveUser("rem_c2", Role.CANDIDATE),
                JobApplicationStatus.PENDING, cutoff, null, false);
        JobApplication recAMatchBlind = saveApplication(jobA, saveUser("rem_c3", Role.CANDIDATE),
                JobApplicationStatus.BLIND_REVIEW, now.plusHours(2), null, false);

        // Excluded cases
        saveApplication(jobA, saveUser("rem_c4", Role.CANDIDATE),
                JobApplicationStatus.PENDING, cutoff.plusMinutes(1), null, false); // beyond cutoff
        saveApplication(jobA, saveUser("rem_c5", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now, null, false); // exact now excluded (> :now)
        saveApplication(jobA, saveUser("rem_c6", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.plusHours(10), null, true); // reminder already sent
        saveApplication(jobA, saveUser("rem_c7", Role.CANDIDATE),
                JobApplicationStatus.SHORTLISTED, now.plusHours(10), null, false); // inactive status
        saveApplication(jobA, saveUser("rem_c8", Role.CANDIDATE),
                JobApplicationStatus.PENDING, null, null, false); // legacy null deadline

        flushAndClear();

        List<JobApplication> results = jobApplicationRepository.findApplicationsNeedingSlaReminder(
                ACTIVE_SLA_STATUSES, now, cutoff);

        assertThat(results)
                .extracting(JobApplication::getId)
                .containsExactly(recAMatchExactCutoff.getId(), recAMatchBlind.getId(), recBMatch.getId());

        for (JobApplication app : results) {
            assertThat(Hibernate.isInitialized(app.getJob())).isTrue();
            assertThat(Hibernate.isInitialized(app.getJob().getRecruiter())).isTrue();
        }
    }

    @Test
    void findApplicationsPastSlaDeadlineFiltersBoundariesAndOrdersByRecruiterAscIdAsc() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 5, 10, 0, 0);

        User recA = saveUser("past_recA", Role.RECRUITER);
        User recB = saveUser("past_recB", Role.RECRUITER);
        assertThat(recA.getId()).isLessThan(recB.getId());

        Job jobA = saveJob(recA, "Past Job A", 7, false);
        Job jobB = saveJob(recB, "Past Job B", 3, true);

        // Insert recB first to verify recruiterId ASC precedes id ASC
        JobApplication recBPast = saveApplication(jobB, saveUser("past_c1", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.minusHours(1), null, false);
        JobApplication recAExactNow = saveApplication(jobA, saveUser("past_c2", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now, null, false);
        JobApplication recABlindPast = saveApplication(jobA, saveUser("past_c3", Role.CANDIDATE),
                JobApplicationStatus.BLIND_REVIEW, now.minusHours(6), null, true);

        // Excluded cases
        saveApplication(jobA, saveUser("past_c4", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.plusMinutes(1), null, false); // not yet past
        saveApplication(jobA, saveUser("past_c5", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false); // already overdue
        saveApplication(jobA, saveUser("past_c6", Role.CANDIDATE),
                JobApplicationStatus.SHORTLISTED, now.minusDays(2), null, false); // already responded
        saveApplication(jobA, saveUser("past_c7", Role.CANDIDATE),
                JobApplicationStatus.PENDING, null, null, false); // legacy null deadline

        flushAndClear();

        List<JobApplication> results = jobApplicationRepository.findApplicationsPastSlaDeadline(
                ACTIVE_SLA_STATUSES, now);

        assertThat(results)
                .extracting(JobApplication::getId)
                .containsExactly(recAExactNow.getId(), recABlindPast.getId(), recBPast.getId());

        for (JobApplication app : results) {
            assertThat(Hibernate.isInitialized(app.getJob())).isTrue();
            assertThat(Hibernate.isInitialized(app.getJob().getRecruiter())).isTrue();
            assertThat(Hibernate.isInitialized(app.getApplicant())).isTrue();
        }
    }

    @Test
    void findOverdueApplicationsPastGraceFiltersBoundariesAndOrdersByRecruiterAscIdAsc() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 20, 9, 0, 0);
        LocalDateTime graceCutoff = now.minusDays(7);

        User recA = saveUser("grace_recA", Role.RECRUITER);
        User recB = saveUser("grace_recB", Role.RECRUITER);
        assertThat(recA.getId()).isLessThan(recB.getId());

        Job jobA = saveJob(recA, "Grace Job A", 7, false);
        Job jobB = saveJob(recB, "Grace Job B", 7, false);

        JobApplication recBPastGrace = saveApplication(jobB, saveUser("grace_c1", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, graceCutoff.minusDays(2), graceCutoff.minusDays(1), false);
        JobApplication recAExactGrace = saveApplication(jobA, saveUser("grace_c2", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, graceCutoff.minusDays(1), graceCutoff, false);
        JobApplication recAPastGrace = saveApplication(jobA, saveUser("grace_c3", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, graceCutoff.minusDays(3), graceCutoff.minusHours(4), false);

        // Excluded cases
        saveApplication(jobA, saveUser("grace_c4", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, graceCutoff.minusDays(1), graceCutoff.plusMinutes(1), false); // still in grace
        saveApplication(jobA, saveUser("grace_c5", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, graceCutoff.minusDays(1), null, false); // null overdueAt
        saveApplication(jobA, saveUser("grace_c6", Role.CANDIDATE),
                JobApplicationStatus.EXPIRED_NO_RESPONSE, graceCutoff.minusDays(3), graceCutoff.minusDays(2), false); // already expired

        flushAndClear();

        List<JobApplication> results = jobApplicationRepository.findOverdueApplicationsPastGrace(
                JobApplicationStatus.OVERDUE, graceCutoff);

        assertThat(results)
                .extracting(JobApplication::getId)
                .containsExactly(recAExactGrace.getId(), recAPastGrace.getId(), recBPastGrace.getId());

        for (JobApplication app : results) {
            assertThat(Hibernate.isInitialized(app.getJob())).isTrue();
            assertThat(Hibernate.isInitialized(app.getJob().getRecruiter())).isTrue();
            assertThat(Hibernate.isInitialized(app.getApplicant())).isTrue();
        }
    }

    @Test
    void dashboardAndActionGateQueriesReturnAccurateCountsDistinctJobIdsAndSortedSummaries() {
        LocalDateTime now = LocalDateTime.of(2026, 7, 10, 15, 0, 0);
        LocalDateTime cutoff = now.plusHours(24);

        User recA = saveUser("dash_recA", Role.RECRUITER);
        User recB = saveUser("dash_recB", Role.RECRUITER);

        Job jobAlpha = saveJob(recA, "Job Alpha", 7, false);
        Job jobBeta = saveJob(recA, "Job Beta", 5, true);
        Job jobGamma = saveJob(recA, "Job Gamma", 10, false);
        Job jobDelta = saveJob(recA, "Job Delta", 7, false);
        Job otherRecJob = saveJob(recB, "Other Rec Job", 7, false);

        // OVERDUE for recA: jobAlpha=1, jobBeta=3, jobGamma=1, jobDelta=0 (total=5)
        saveApplication(jobAlpha, saveUser("d_o1", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);
        saveApplication(jobBeta, saveUser("d_o2", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);
        saveApplication(jobBeta, saveUser("d_o3", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);
        saveApplication(jobBeta, saveUser("d_o4", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);
        saveApplication(jobGamma, saveUser("d_o5", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);

        // Active (PENDING / BLIND_REVIEW) for recA: 4 total, 2 due soon (including reminderSent=true)
        saveApplication(jobAlpha, saveUser("d_p1", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.plusHours(5), null, false); // due soon
        saveApplication(jobBeta, saveUser("d_p2", Role.CANDIDATE),
                JobApplicationStatus.BLIND_REVIEW, cutoff, null, true); // due soon (exact cutoff, reminder already sent)
        saveApplication(jobDelta, saveUser("d_p3", Role.CANDIDATE),
                JobApplicationStatus.PENDING, cutoff.plusHours(2), null, false); // not due soon
        saveApplication(jobDelta, saveUser("d_p4", Role.CANDIDATE),
                JobApplicationStatus.PENDING, null, null, false); // active, null deadline (not due soon)

        // Inactive status for recA (excluded from active & overdue counts)
        saveApplication(jobDelta, saveUser("d_s1", Role.CANDIDATE),
                JobApplicationStatus.SHORTLISTED, now.plusHours(3), null, false);

        // Applications for recB (must be isolated from recA)
        saveApplication(otherRecJob, saveUser("d_b1", Role.CANDIDATE),
                JobApplicationStatus.OVERDUE, now.minusDays(2), now.minusDays(1), false);
        saveApplication(otherRecJob, saveUser("d_b2", Role.CANDIDATE),
                JobApplicationStatus.PENDING, now.plusHours(4), null, false);

        flushAndClear();

        List<Long> overdueJobIds = jobApplicationRepository.findDistinctJobIdsByRecruiterIdAndStatus(
                recA.getId(), JobApplicationStatus.OVERDUE);
        assertThat(overdueJobIds).containsExactly(jobAlpha.getId(), jobBeta.getId(), jobGamma.getId());

        long overdueCount = jobApplicationRepository.countByJobRecruiterIdAndStatus(
                recA.getId(), JobApplicationStatus.OVERDUE);
        assertThat(overdueCount).isEqualTo(5L);

        long activePendingCount = jobApplicationRepository.countByJobRecruiterIdAndStatusIn(
                recA.getId(), ACTIVE_SLA_STATUSES);
        assertThat(activePendingCount).isEqualTo(4L);

        long dueSoonCount = jobApplicationRepository.countDueSoonByRecruiterId(
                recA.getId(), ACTIVE_SLA_STATUSES, now, cutoff);
        assertThat(dueSoonCount).isEqualTo(2L);

        List<JobApplicationRepository.OverdueJobCountProjection> summaries =
                jobApplicationRepository.findOverdueJobSummariesByRecruiterId(
                        recA.getId(), JobApplicationStatus.OVERDUE);

        assertThat(summaries).hasSize(3);
        // Sorted by overdueCount DESC, then jobId ASC (jobBeta: 3, jobAlpha: 1, jobGamma: 1)
        assertThat(summaries.get(0).getJobId()).isEqualTo(jobBeta.getId());
        assertThat(summaries.get(0).getJobTitle()).isEqualTo("Job Beta");
        assertThat(summaries.get(0).getOverdueCount()).isEqualTo(3L);

        assertThat(summaries.get(1).getJobId()).isEqualTo(jobAlpha.getId());
        assertThat(summaries.get(1).getJobTitle()).isEqualTo("Job Alpha");
        assertThat(summaries.get(1).getOverdueCount()).isEqualTo(1L);

        assertThat(summaries.get(2).getJobId()).isEqualTo(jobGamma.getId());
        assertThat(summaries.get(2).getJobTitle()).isEqualTo("Job Gamma");
        assertThat(summaries.get(2).getOverdueCount()).isEqualTo(1L);
    }

    @Test
    void persistsAllPhase1EntityColumnsAndRejectionReasonCategoryOptionsOnH2() {
        User rec = saveUser("col_rec", Role.RECRUITER);
        User cand = saveUser("col_cand", Role.CANDIDATE);
        Job job = saveJob(rec, "Blind Mode Job", 14, true);

        LocalDateTime deadline = LocalDateTime.of(2026, 8, 1, 12, 0, 0);
        LocalDateTime overdueAt = LocalDateTime.of(2026, 8, 1, 12, 30, 0);
        LocalDateTime unmaskedAt = LocalDateTime.of(2026, 8, 2, 9, 0, 0);
        LocalDateTime respondedAt = LocalDateTime.of(2026, 8, 2, 9, 0, 0);

        JobApplication app = new JobApplication();
        app.setJob(job);
        app.setApplicant(cand);
        app.setAppliedCvUrl(null); // Nullable for blind / micro-task flow
        app.setStatus(JobApplicationStatus.EXPIRED_NO_RESPONSE);
        app.setAnonymousCode("CAND-ABCD");
        app.setBlind(true);
        app.setUnmaskedAt(unmaskedAt);
        app.setSlaDeadlineAt(deadline);
        app.setSlaOverdueAt(overdueAt);
        app.setFirstRespondedAt(respondedAt);
        app.setSlaMet(false);
        app.setSlaReminderSent(true);
        app.setRejectionTags("[\"SKILL_GAP_TECHNICAL\"]");
        app.setRejectionNote("Needs stronger Java concurrency practice.");
        JobApplication savedApp = jobApplicationRepository.saveAndFlush(app);

        CategoryOption reason = new CategoryOption();
        reason.setCategoryKey(CategoryKey.REJECTION_REASONS);
        reason.setValue("TEST_REASON_" + UUID.randomUUID());
        reason.setLabel("Test Rejection Reason");
        reason.setSortOrder(1);
        reason.setActive(true);
        categoryOptionRepository.saveAndFlush(reason);

        flushAndClear();

        Job reloadedJob = jobRepository.findById(job.getId()).orElseThrow();
        assertThat(reloadedJob.getSlaDays()).isEqualTo(14);
        assertThat(reloadedJob.isBlindModeEnabled()).isTrue();

        JobApplication reloadedApp = jobApplicationRepository.findById(savedApp.getId()).orElseThrow();
        assertThat(reloadedApp.getAppliedCvUrl()).isNull();
        assertThat(reloadedApp.getStatus()).isEqualTo(JobApplicationStatus.EXPIRED_NO_RESPONSE);
        assertThat(reloadedApp.getAnonymousCode()).isEqualTo("CAND-ABCD");
        assertThat(reloadedApp.isBlind()).isTrue();
        assertThat(reloadedApp.getUnmaskedAt()).isEqualTo(unmaskedAt);
        assertThat(reloadedApp.getSlaDeadlineAt()).isEqualTo(deadline);
        assertThat(reloadedApp.getSlaOverdueAt()).isEqualTo(overdueAt);
        assertThat(reloadedApp.getFirstRespondedAt()).isEqualTo(respondedAt);
        assertThat(reloadedApp.getSlaMet()).isFalse();
        assertThat(reloadedApp.isSlaReminderSent()).isTrue();
        assertThat(reloadedApp.getRejectionTags()).isEqualTo("[\"SKILL_GAP_TECHNICAL\"]");
        assertThat(reloadedApp.getRejectionNote()).isEqualTo("Needs stronger Java concurrency practice.");

        List<CategoryOption> reasons = categoryOptionRepository
                .findByCategoryKeyAndActiveTrueOrderBySortOrderAscLabelAsc(CategoryKey.REJECTION_REASONS);
        assertThat(reasons).extracting(CategoryOption::getValue).contains(reason.getValue());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private User saveUser(String prefix, Role role) {
        User user = new User();
        user.setEmail(prefix + "_" + UUID.randomUUID() + "@sla-test.local");
        user.setFirstName("First");
        user.setLastName("Last");
        user.setRole(role);
        user.setDeleted(false);
        return userRepository.saveAndFlush(user);
    }

    private Company saveCompany(
            User recruiter,
            String taxCodePrefix,
            int totalEvaluated,
            int onTimeCount,
            int overdueActiveCount,
            int respondedCount,
            Double avgResponseHours,
            boolean postingBlocked) {
        Company company = new Company();
        company.setRecruiter(recruiter);
        company.setLogoUrl("https://cdn.example.com/logo.png");
        company.setCoverUrl("https://cdn.example.com/cover.png");
        company.setCompanyFullName("Company " + taxCodePrefix);
        company.setCompanyDisplayName("Display " + taxCodePrefix);
        company.setTaxCode(taxCodePrefix + "-" + UUID.randomUUID().toString().substring(0, 8));
        company.setBillingAddress("123 Le Loi");
        company.setCompanySize("50-100");
        company.setCompanyPhone("0901234567");
        company.setAddresses("[{\"detail\":\"123 Le Loi\"}]");
        company.setSlaTotalEvaluated(totalEvaluated);
        company.setSlaOnTimeCount(onTimeCount);
        company.setSlaOverdueActiveCount(overdueActiveCount);
        company.setSlaRespondedCount(respondedCount);
        company.setAvgResponseHours(avgResponseHours);
        company.setPostingBlockedBySla(postingBlocked);
        return companyRepository.saveAndFlush(company);
    }

    private Job saveJob(User recruiter, String title, int slaDays, boolean blindModeEnabled) {
        Job job = new Job();
        job.setTitle(title);
        job.setCompany("Test Company");
        job.setRecruiter(recruiter);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setSlaDays(slaDays);
        job.setBlindModeEnabled(blindModeEnabled);
        return jobRepository.saveAndFlush(job);
    }

    private JobApplication saveApplication(
            Job job,
            User applicant,
            JobApplicationStatus status,
            LocalDateTime slaDeadlineAt,
            LocalDateTime slaOverdueAt,
            boolean slaReminderSent) {
        JobApplication app = new JobApplication();
        app.setJob(job);
        app.setApplicant(applicant);
        app.setAppliedCvUrl("https://cdn.example.com/cv.pdf");
        app.setStatus(status);
        app.setBlind(status == JobApplicationStatus.BLIND_REVIEW);
        app.setSlaDeadlineAt(slaDeadlineAt);
        app.setSlaOverdueAt(slaOverdueAt);
        app.setSlaReminderSent(slaReminderSent);
        return jobApplicationRepository.saveAndFlush(app);
    }
}
