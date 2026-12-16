package com.internhiring.backend.service;

import com.internhiring.backend.dto.JobResponse;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.MicroTaskFormat;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class JobRankingIntegrationTests {

    @Autowired
    private DefenseQuestionGenerator defenseQuestionGenerator;

    @Autowired
    private JobService jobService;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private UserRepository userRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void springContextWiresGeminiDefenseQuestionGeneratorAsPrimaryAndFallsBackInTestProfile() {
        assertThat(defenseQuestionGenerator).isInstanceOf(GeminiDefenseQuestionGenerator.class);

        JobMicroTask microTask = new JobMicroTask();
        microTask.setTitle("SQL Optimization");
        microTask.setPrompt("Optimize the slow reporting query.");
        microTask.setTaskFormat(MicroTaskFormat.TEXT_MARKDOWN);
        microTask.setDurationMinutes(20);
        microTask.setFallbackDefenseQuestion("Why did you add a composite index on (status, created_at)?");

        MicroTaskSubmission submission = new MicroTaskSubmission();
        submission.setContent("CREATE INDEX idx_jobs_status_created ON jobs (status, created_at DESC); -- avoids full table scan");

        DefenseQuestionGenerator.GeneratedDefenseQuestion result =
                defenseQuestionGenerator.generate(microTask, submission);

        assertThat(result.source()).isEqualTo(DefenseSource.RECRUITER_FALLBACK);
        assertThat(result.question()).isEqualTo("Why did you add a composite index on (status, created_at)?");
    }

    @Test
    void availableJobsAppliesFourTierDbRankingAcrossMultiplePages() {
        User recA = saveRecruiter("rank_a");
        User recB = saveRecruiter("rank_b");
        User recC = saveRecruiter("rank_c");
        User recE = saveRecruiter("rank_e");
        User recF = saveRecruiter("rank_f");

        saveCompany(recA, "RANK-A", 10, 9, false); // 90%, unblocked
        saveCompany(recB, "RANK-B", 0, 0, false);  // new company (0/0), unblocked
        saveCompany(recC, "RANK-C", 10, 8, false); // 80%, unblocked
        saveCompany(recE, "RANK-E", 5, 3, false);  // 60%, unblocked
        saveCompany(recF, "RANK-F", 10, 9, true);  // 90%, BLOCKED

        // Tier 1: Job B (newer) before Job A (older)
        Job jobA = savePublicJob(recA, "Job A - Blind 90%", true, 0L, 0L);
        Job jobB = savePublicJob(recB, "Job B - Blind New", true, 0L, 0L);
        // Tier 2: Job C (newest in tier 2) before Job D (older admin job, recruiter=null)
        Job jobC = savePublicJob(recC, "Job C - Normal 80%", false, 0L, 0L);
        Job jobD = savePublicJob(null, "Job D - Admin Normal", false, 0L, 0L);
        // Tier 3: Job E (Blind 60%, newer than A/B/C/D)
        Job jobE = savePublicJob(recE, "Job E - Blind 60%", true, 0L, 0L);
        // Tier 4: Job F (Blocked, newest of all)
        Job jobF = savePublicJob(recF, "Job F - Blocked 90%", true, 0L, 0L);

        // Set explicit created_at timestamps via native SQL (since Job.createdAt has updatable = false)
        setCreatedAt(jobA.getId(), LocalDateTime.of(2026, 9, 1, 10, 0, 0));
        setCreatedAt(jobB.getId(), LocalDateTime.of(2026, 9, 2, 10, 0, 0));
        setCreatedAt(jobD.getId(), LocalDateTime.of(2026, 9, 3, 10, 0, 0));
        setCreatedAt(jobC.getId(), LocalDateTime.of(2026, 9, 6, 10, 0, 0));
        setCreatedAt(jobE.getId(), LocalDateTime.of(2026, 9, 7, 10, 0, 0));
        setCreatedAt(jobF.getId(), LocalDateTime.of(2026, 9, 8, 10, 0, 0));

        entityManager.flush();
        entityManager.clear();

        Page<JobResponse> page0 = jobService.getAvailableJobs(PageRequest.of(0, 3));
        Page<JobResponse> page1 = jobService.getAvailableJobs(PageRequest.of(1, 3));

        assertThat(page0.getTotalElements()).isEqualTo(6L);
        assertThat(page0.getTotalPages()).isEqualTo(2);
        assertThat(page0.getContent())
                .extracting(JobResponse::id)
                .containsExactly(jobB.getId(), jobA.getId(), jobC.getId());

        assertThat(page1.getTotalElements()).isEqualTo(6L);
        assertThat(page1.getTotalPages()).isEqualTo(2);
        assertThat(page1.getContent())
                .extracting(JobResponse::id)
                .containsExactly(jobD.getId(), jobE.getId(), jobF.getId());

        List<Long> combinedIds = new ArrayList<>();
        page0.getContent().forEach(j -> combinedIds.add(j.id()));
        page1.getContent().forEach(j -> combinedIds.add(j.id()));
        assertThat(combinedIds).doesNotHaveDuplicates().hasSize(6);
    }

    @Test
    void featuredJobsDownranksPostingBlockedCompaniesBelowUnblockedCompanies() {
        User recUnblocked = saveRecruiter("feat_ok");
        User recBlocked = saveRecruiter("feat_blk");

        saveCompany(recUnblocked, "FEAT-OK", 10, 9, false);
        saveCompany(recBlocked, "FEAT-BLK", 10, 9, true);

        // Unblocked job qualifies via viewCount > 10 with favoriteCount = 5
        Job unblockedFeatured = savePublicJob(recUnblocked, "Unblocked Featured", false, 20L, 5L);
        // Blocked job has much higher favoriteCount = 100 and viewCount = 500, but must still rank AFTER
        Job blockedFeatured = savePublicJob(recBlocked, "Blocked Super Popular", true, 500L, 100L);

        entityManager.flush();
        entityManager.clear();

        Page<JobResponse> featured = jobService.getFeaturedJobs(PageRequest.of(0, 10));

        assertThat(featured.getContent())
                .extracting(JobResponse::id)
                .containsExactly(unblockedFeatured.getId(), blockedFeatured.getId());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User saveRecruiter(String prefix) {
        User u = new User();
        u.setEmail(prefix + "_" + UUID.randomUUID() + "@rank-test.local");
        u.setFirstName("Rec");
        u.setLastName(prefix);
        u.setRole(Role.RECRUITER);
        u.setDeleted(false);
        return userRepository.saveAndFlush(u);
    }

    private Company saveCompany(
            User recruiter,
            String taxPrefix,
            int totalEvaluated,
            int onTimeCount,
            boolean postingBlocked) {
        Company c = new Company();
        c.setRecruiter(recruiter);
        c.setLogoUrl("https://cdn.example.com/logo.png");
        c.setCoverUrl("https://cdn.example.com/cover.png");
        c.setCompanyFullName("Company " + taxPrefix);
        c.setCompanyDisplayName("Display " + taxPrefix);
        c.setTaxCode(taxPrefix + "-" + UUID.randomUUID().toString().substring(0, 8));
        c.setBillingAddress("123 Le Loi");
        c.setCompanySize("50-100");
        c.setCompanyPhone("0901234567");
        c.setAddresses("[{\"detail\":\"123 Le Loi\"}]");
        c.setSlaTotalEvaluated(totalEvaluated);
        c.setSlaOnTimeCount(onTimeCount);
        c.setSlaOverdueActiveCount(postingBlocked ? 3 : 0);
        c.setPostingBlockedBySla(postingBlocked);
        return companyRepository.saveAndFlush(c);
    }

    private Job savePublicJob(
            User recruiter,
            String title,
            boolean blindMode,
            long viewCount,
            long favoriteCount) {
        Job j = new Job();
        j.setTitle(title);
        j.setCompany("Company");
        j.setRecruiter(recruiter);
        j.setStatus(JobStatus.APPROVED);
        j.setHidden(false);
        j.setDeletedAt(null);
        j.setApplicationDeadline(LocalDate.now().plusDays(30));
        j.setSlaDays(7);
        j.setBlindModeEnabled(blindMode);
        j.setViewCount(viewCount);
        j.setFavoriteCount(favoriteCount);
        return jobRepository.saveAndFlush(j);
    }

    private void setCreatedAt(Long jobId, LocalDateTime createdAt) {
        entityManager.createNativeQuery("UPDATE jobs SET created_at = :ts WHERE id = :id")
                .setParameter("ts", createdAt)
                .setParameter("id", jobId)
                .executeUpdate();
    }
}
