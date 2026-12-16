package com.internhiring.backend.service;

import com.internhiring.backend.entity.AuthenticityLevel;
import com.internhiring.backend.entity.DefenseSource;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.JobMicroTask;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.MicroTaskFormat;
import com.internhiring.backend.entity.MicroTaskSnapshot;
import com.internhiring.backend.entity.MicroTaskSubmission;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobMicroTaskRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.MicroTaskSnapshotRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MicroTaskPhase2RepositoryIntegrationTests {

    @Autowired
    private JobMicroTaskRepository jobMicroTaskRepository;

    @Autowired
    private MicroTaskSubmissionRepository microTaskSubmissionRepository;

    @Autowired
    private MicroTaskSnapshotRepository microTaskSnapshotRepository;

    @Autowired
    private JobApplicationRepository jobApplicationRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private UserRepository userRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void persistsFullMicroTaskEntitiesAndVerifiesLookupAndBatchQueries() {
        LocalDateTime startedAt = LocalDateTime.of(2026, 9, 1, 10, 0, 0);
        LocalDateTime deadlineAt = startedAt.plusMinutes(25);
        LocalDateTime submittedAt = startedAt.plusMinutes(15);
        LocalDateTime defStartedAt = submittedAt;
        LocalDateTime defDeadlineAt = submittedAt.plusSeconds(65);
        LocalDateTime defSubmittedAt = submittedAt.plusSeconds(35);

        User rec = saveUser("mt_rec", Role.RECRUITER);
        User cand1 = saveUser("mt_cand1", Role.CANDIDATE);
        User cand2 = saveUser("mt_cand2", Role.CANDIDATE);

        Job job1 = saveJob(rec, "Blind Java Job", true);
        Job job2 = saveJob(rec, "Blind SQL Job", true);
        Job job3 = saveJob(rec, "Normal Job", false);

        JobMicroTask task1 = saveMicroTask(job1, "Java Task", MicroTaskFormat.CODE_EDITOR, "java", 25);
        JobMicroTask task2 = saveMicroTask(job2, "SQL Task", MicroTaskFormat.TEXT_MARKDOWN, null, 15);

        JobApplication app1 = saveBlindApplication(job1, cand1, JobApplicationStatus.BLIND_REVIEW, "CAND-11AA22");
        JobApplication app2 = saveBlindApplication(job2, cand2, JobApplicationStatus.BLIND_REVIEW, "CAND-33BB44");

        MicroTaskSubmission sub1 = new MicroTaskSubmission();
        sub1.setApplication(app1);
        sub1.setStartedAt(startedAt);
        sub1.setDeadlineAt(deadlineAt);
        sub1.setSubmittedAt(submittedAt);
        sub1.setContent("public class Answer {}");
        sub1.setTotalPasteEvents(1);
        sub1.setMaxPasteChars(42);
        sub1.setTotalTabSwitches(2);
        sub1.setAuthenticityLevel(AuthenticityLevel.HIGH);
        sub1.setAuthenticityFlags("[]");
        sub1.setDefenseQuestion("Why HashMap?");
        sub1.setDefenseSource(DefenseSource.RECRUITER_FALLBACK);
        sub1.setDefenseStartedAt(defStartedAt);
        sub1.setDefenseDeadlineAt(defDeadlineAt);
        sub1.setDefenseSubmittedAt(defSubmittedAt);
        sub1.setDefenseAnswer("Average O(1) lookup");
        sub1 = microTaskSubmissionRepository.saveAndFlush(sub1);

        MicroTaskSubmission sub2 = saveSubmission(app2, startedAt, deadlineAt, submittedAt, defDeadlineAt);

        // Save snapshots intentionally out of seqNo order (3, 1, 2)
        saveSnapshot(sub1, 3, startedAt.plusMinutes(12), 220, 60, 0, 0, 1, "snap-3");
        saveSnapshot(sub1, 1, startedAt.plusMinutes(4), 80, 80, 1, 42, 1, "snap-1");
        saveSnapshot(sub1, 2, startedAt.plusMinutes(8), 160, 80, 0, 0, 0, null);

        flushAndClear();

        // JobMicroTaskRepository: findByJobId & findByJobIdIn
        Optional<JobMicroTask> loadedTask1 = jobMicroTaskRepository.findByJobId(job1.getId());
        assertThat(loadedTask1).isPresent();
        assertThat(loadedTask1.get().getId()).isEqualTo(task1.getId());
        assertThat(loadedTask1.get().getTaskFormat()).isEqualTo(MicroTaskFormat.CODE_EDITOR);
        assertThat(loadedTask1.get().getCodeLanguage()).isEqualTo("java");
        assertThat(loadedTask1.get().getDurationMinutes()).isEqualTo(25);
        assertThat(jobMicroTaskRepository.findByJobId(job3.getId())).isEmpty();

        List<JobMicroTask> batchTasks = jobMicroTaskRepository.findByJobIdIn(List.of(job1.getId(), job2.getId(), job3.getId()));
        assertThat(batchTasks)
                .extracting(JobMicroTask::getId)
                .containsExactlyInAnyOrder(task1.getId(), task2.getId());

        // JobApplicationRepository: findByJobIdAndApplicantId & existsByJobIdAndAnonymousCode
        Optional<JobApplication> foundApp = jobApplicationRepository.findByJobIdAndApplicantId(job1.getId(), cand1.getId());
        assertThat(foundApp).isPresent();
        assertThat(foundApp.get().getId()).isEqualTo(app1.getId());
        assertThat(jobApplicationRepository.findByJobIdAndApplicantId(job1.getId(), cand2.getId())).isEmpty();

        assertThat(jobApplicationRepository.existsByJobIdAndAnonymousCode(job1.getId(), "CAND-11AA22")).isTrue();
        assertThat(jobApplicationRepository.existsByJobIdAndAnonymousCode(job2.getId(), "CAND-11AA22")).isFalse();
        assertThat(jobApplicationRepository.existsByJobIdAndAnonymousCode(job1.getId(), "CAND-FFFFFF")).isFalse();

        // MicroTaskSubmissionRepository: findByApplicationId & findByApplicationIdIn
        Optional<MicroTaskSubmission> loadedSub1 = microTaskSubmissionRepository.findByApplicationId(app1.getId());
        assertThat(loadedSub1).isPresent();
        assertThat(loadedSub1.get().getContent()).isEqualTo("public class Answer {}");
        assertThat(loadedSub1.get().getAuthenticityLevel()).isEqualTo(AuthenticityLevel.HIGH);
        assertThat(loadedSub1.get().getDefenseSource()).isEqualTo(DefenseSource.RECRUITER_FALLBACK);
        assertThat(loadedSub1.get().getDefenseAnswer()).isEqualTo("Average O(1) lookup");
        assertThat(loadedSub1.get().getTotalPasteEvents()).isEqualTo(1);
        assertThat(loadedSub1.get().getMaxPasteChars()).isEqualTo(42);
        assertThat(loadedSub1.get().getTotalTabSwitches()).isEqualTo(2);

        List<MicroTaskSubmission> batchSubs = microTaskSubmissionRepository.findByApplicationIdIn(
                List.of(app1.getId(), app2.getId(), -1L));
        assertThat(batchSubs)
                .extracting(MicroTaskSubmission::getId)
                .containsExactlyInAnyOrder(sub1.getId(), sub2.getId());

        // MicroTaskSnapshotRepository: order asc, top desc, exists, count
        List<MicroTaskSnapshot> orderedSnaps = microTaskSnapshotRepository.findBySubmissionIdOrderBySeqNoAsc(sub1.getId());
        assertThat(orderedSnaps).extracting(MicroTaskSnapshot::getSeqNo).containsExactly(1, 2, 3);
        assertThat(orderedSnaps.get(0).getContentSnapshot()).isEqualTo("snap-1");
        assertThat(orderedSnaps.get(1).getContentSnapshot()).isNull();

        Optional<MicroTaskSnapshot> latestSnap = microTaskSnapshotRepository.findTopBySubmissionIdOrderBySeqNoDesc(sub1.getId());
        assertThat(latestSnap).isPresent();
        assertThat(latestSnap.get().getSeqNo()).isEqualTo(3);

        assertThat(microTaskSnapshotRepository.existsBySubmissionIdAndSeqNo(sub1.getId(), 2)).isTrue();
        assertThat(microTaskSnapshotRepository.existsBySubmissionIdAndSeqNo(sub1.getId(), 99)).isFalse();
        assertThat(microTaskSnapshotRepository.countBySubmissionId(sub1.getId())).isEqualTo(3L);
    }

    @Test
    void snapshotEnforcesUniqueSubmissionIdAndSeqNoConstraintOnH2() {
        LocalDateTime now = LocalDateTime.of(2026, 9, 2, 10, 0, 0);
        User rec = saveUser("uq_rec", Role.RECRUITER);
        User cand = saveUser("uq_cand", Role.CANDIDATE);
        Job job = saveJob(rec, "Unique Snap Job", true);
        JobApplication app = saveBlindApplication(job, cand, JobApplicationStatus.IN_PROGRESS, "CAND-UQ0001");
        MicroTaskSubmission sub = saveSubmission(app, now, now.plusMinutes(20), null, null);

        saveSnapshot(sub, 1, now.plusMinutes(1), 50, 50, 0, 0, 0, "first");

        MicroTaskSnapshot duplicate = new MicroTaskSnapshot();
        duplicate.setSubmission(sub);
        duplicate.setSeqNo(1);
        duplicate.setCapturedAt(now.plusMinutes(2));
        duplicate.setContentLength(60);
        duplicate.setDeltaChars(10);

        assertThatThrownBy(() -> microTaskSnapshotRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findAbandonedInProgressSubmissionsRespectsCutoffOrdersByRecruiterAscAppAscAndIncludesNullRecruiter() {
        LocalDateTime cutoff = LocalDateTime.of(2026, 9, 10, 12, 0, 0);

        User recA = saveUser("abip_recA", Role.RECRUITER);
        User recB = saveUser("abip_recB", Role.RECRUITER);
        assertThat(recA.getId()).isLessThan(recB.getId());

        Job jobA = saveJob(recA, "Job A", true);
        Job jobB = saveJob(recB, "Job B", true);
        Job adminOrphanJob = saveJob(null, "Admin Orphan Job", true);

        // Insert recB BEFORE recA to prove order by recruiterId ASC, applicationId ASC
        JobApplication appB = saveBlindApplication(jobB, saveUser("abip_c1", Role.CANDIDATE), JobApplicationStatus.IN_PROGRESS, "CAND-IP0001");
        MicroTaskSubmission subB = saveSubmission(appB, cutoff.minusMinutes(30), cutoff.minusMinutes(1), null, null);

        JobApplication appAExact = saveBlindApplication(jobA, saveUser("abip_c2", Role.CANDIDATE), JobApplicationStatus.IN_PROGRESS, "CAND-IP0002");
        MicroTaskSubmission subAExact = saveSubmission(appAExact, cutoff.minusMinutes(20), cutoff, null, null);

        JobApplication appAPast = saveBlindApplication(jobA, saveUser("abip_c3", Role.CANDIDATE), JobApplicationStatus.IN_PROGRESS, "CAND-IP0003");
        MicroTaskSubmission subAPast = saveSubmission(appAPast, cutoff.minusMinutes(40), cutoff.minusMinutes(10), null, null);

        // Admin job with recruiter = null must be returned via left join fetch
        JobApplication appNullRec = saveBlindApplication(adminOrphanJob, saveUser("abip_c4", Role.CANDIDATE), JobApplicationStatus.IN_PROGRESS, "CAND-IP0004");
        MicroTaskSubmission subNullRec = saveSubmission(appNullRec, cutoff.minusMinutes(35), cutoff.minusMinutes(5), null, null);

        // Excluded cases
        JobApplication notYetExpired = saveBlindApplication(jobA, saveUser("abip_c5", Role.CANDIDATE), JobApplicationStatus.IN_PROGRESS, "CAND-IP0005");
        saveSubmission(notYetExpired, cutoff.minusMinutes(19), cutoff.plusSeconds(1), null, null);

        JobApplication wrongStatus = saveBlindApplication(jobA, saveUser("abip_c6", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-IP0006");
        saveSubmission(wrongStatus, cutoff.minusMinutes(40), cutoff.minusMinutes(20), cutoff.minusMinutes(20), cutoff.plusSeconds(30));

        flushAndClear();

        List<MicroTaskSubmission> results = microTaskSubmissionRepository.findAbandonedInProgressSubmissions(
                JobApplicationStatus.IN_PROGRESS, cutoff);

        assertThat(results)
                .extracting(MicroTaskSubmission::getId)
                .containsExactlyInAnyOrder(subAExact.getId(), subAPast.getId(), subB.getId(), subNullRec.getId());

        // Non-null recruiter submissions must follow recruiterId ASC, applicationId ASC
        List<Long> nonNullRecruiterSubIds = results.stream()
                .filter(s -> s.getApplication().getJob().getRecruiter() != null)
                .map(MicroTaskSubmission::getId)
                .toList();
        assertThat(nonNullRecruiterSubIds).containsExactly(subAExact.getId(), subAPast.getId(), subB.getId());

        for (MicroTaskSubmission s : results) {
            assertThat(Hibernate.isInitialized(s.getApplication())).isTrue();
            assertThat(Hibernate.isInitialized(s.getApplication().getJob())).isTrue();
            assertThat(Hibernate.isInitialized(s.getApplication().getApplicant())).isTrue();
        }
    }

    @Test
    void findAbandonedAwaitingDefenseSubmissionsRespectsCutoffOrdersByRecruiterAscAppAscAndIncludesNullRecruiter() {
        LocalDateTime cutoff = LocalDateTime.of(2026, 9, 12, 14, 0, 0);

        User recA = saveUser("abdf_recA", Role.RECRUITER);
        User recB = saveUser("abdf_recB", Role.RECRUITER);
        assertThat(recA.getId()).isLessThan(recB.getId());

        Job jobA = saveJob(recA, "Defense Job A", true);
        Job jobB = saveJob(recB, "Defense Job B", true);
        Job adminOrphanJob = saveJob(null, "Defense Orphan Job", true);

        JobApplication appB = saveBlindApplication(jobB, saveUser("abdf_c1", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0001");
        MicroTaskSubmission subB = saveSubmission(appB, cutoff.minusMinutes(30), cutoff.minusMinutes(10), cutoff.minusMinutes(10), cutoff.minusMinutes(1));

        JobApplication appAExact = saveBlindApplication(jobA, saveUser("abdf_c2", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0002");
        MicroTaskSubmission subAExact = saveSubmission(appAExact, cutoff.minusMinutes(30), cutoff.minusMinutes(10), cutoff.minusMinutes(10), cutoff);

        JobApplication appAPast = saveBlindApplication(jobA, saveUser("abdf_c3", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0003");
        MicroTaskSubmission subAPast = saveSubmission(appAPast, cutoff.minusMinutes(35), cutoff.minusMinutes(15), cutoff.minusMinutes(15), cutoff.minusMinutes(4));

        JobApplication appNullRec = saveBlindApplication(adminOrphanJob, saveUser("abdf_c4", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0004");
        MicroTaskSubmission subNullRec = saveSubmission(appNullRec, cutoff.minusMinutes(30), cutoff.minusMinutes(10), cutoff.minusMinutes(10), cutoff.minusMinutes(2));

        // Excluded cases
        JobApplication notYetExpired = saveBlindApplication(jobA, saveUser("abdf_c5", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0005");
        saveSubmission(notYetExpired, cutoff.minusMinutes(20), cutoff.minusMinutes(1), cutoff.minusMinutes(1), cutoff.plusSeconds(1));

        JobApplication nullDefDeadline = saveBlindApplication(jobA, saveUser("abdf_c6", Role.CANDIDATE), JobApplicationStatus.AWAITING_DEFENSE, "CAND-DF0006");
        saveSubmission(nullDefDeadline, cutoff.minusMinutes(20), cutoff.minusMinutes(5), cutoff.minusMinutes(5), null);

        JobApplication alreadyBlindReview = saveBlindApplication(jobA, saveUser("abdf_c7", Role.CANDIDATE), JobApplicationStatus.BLIND_REVIEW, "CAND-DF0007");
        saveSubmission(alreadyBlindReview, cutoff.minusMinutes(40), cutoff.minusMinutes(20), cutoff.minusMinutes(20), cutoff.minusMinutes(10));

        flushAndClear();

        List<MicroTaskSubmission> results = microTaskSubmissionRepository.findAbandonedAwaitingDefenseSubmissions(
                JobApplicationStatus.AWAITING_DEFENSE, cutoff);

        assertThat(results)
                .extracting(MicroTaskSubmission::getId)
                .containsExactlyInAnyOrder(subAExact.getId(), subAPast.getId(), subB.getId(), subNullRec.getId());

        List<Long> nonNullRecruiterSubIds = results.stream()
                .filter(s -> s.getApplication().getJob().getRecruiter() != null)
                .map(MicroTaskSubmission::getId)
                .toList();
        assertThat(nonNullRecruiterSubIds).containsExactly(subAExact.getId(), subAPast.getId(), subB.getId());

        for (MicroTaskSubmission s : results) {
            assertThat(Hibernate.isInitialized(s.getApplication())).isTrue();
            assertThat(Hibernate.isInitialized(s.getApplication().getJob())).isTrue();
            assertThat(Hibernate.isInitialized(s.getApplication().getApplicant())).isTrue();
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private User saveUser(String prefix, Role role) {
        User u = new User();
        u.setEmail(prefix + "_" + UUID.randomUUID() + "@mt-test.local");
        u.setFirstName("First");
        u.setLastName("Last");
        u.setRole(role);
        u.setDeleted(false);
        return userRepository.saveAndFlush(u);
    }

    private Job saveJob(User recruiter, String title, boolean blindMode) {
        Job j = new Job();
        j.setTitle(title);
        j.setCompany("Test Co");
        j.setRecruiter(recruiter);
        j.setStatus(JobStatus.APPROVED);
        j.setHidden(false);
        j.setSlaDays(7);
        j.setBlindModeEnabled(blindMode);
        return jobRepository.saveAndFlush(j);
    }

    private JobMicroTask saveMicroTask(
            Job job,
            String title,
            MicroTaskFormat format,
            String codeLanguage,
            int durationMinutes) {
        JobMicroTask mt = new JobMicroTask();
        mt.setJob(job);
        mt.setTitle(title);
        mt.setPrompt("Prompt for " + title);
        mt.setTaskFormat(format);
        mt.setCodeLanguage(codeLanguage);
        mt.setStarterCode("// starter");
        mt.setDurationMinutes(durationMinutes);
        mt.setFallbackDefenseQuestion("Explain your trade-offs");
        mt.setEvaluationRubric("Clarity 100%");
        return jobMicroTaskRepository.saveAndFlush(mt);
    }

    private JobApplication saveBlindApplication(
            Job job,
            User applicant,
            JobApplicationStatus status,
            String anonymousCode) {
        JobApplication app = new JobApplication();
        app.setJob(job);
        app.setApplicant(applicant);
        app.setAppliedCvUrl(null);
        app.setStatus(status);
        app.setBlind(true);
        app.setAnonymousCode(anonymousCode);
        return jobApplicationRepository.saveAndFlush(app);
    }

    private MicroTaskSubmission saveSubmission(
            JobApplication app,
            LocalDateTime startedAt,
            LocalDateTime deadlineAt,
            LocalDateTime submittedAt,
            LocalDateTime defenseDeadlineAt) {
        MicroTaskSubmission sub = new MicroTaskSubmission();
        sub.setApplication(app);
        sub.setStartedAt(startedAt);
        sub.setDeadlineAt(deadlineAt);
        sub.setSubmittedAt(submittedAt);
        sub.setDefenseDeadlineAt(defenseDeadlineAt);
        sub.setContent("work content");
        return microTaskSubmissionRepository.saveAndFlush(sub);
    }

    private MicroTaskSnapshot saveSnapshot(
            MicroTaskSubmission sub,
            int seqNo,
            LocalDateTime capturedAt,
            int contentLength,
            int deltaChars,
            int pasteEventsDelta,
            int maxPasteCharsDelta,
            int tabSwitchesDelta,
            String contentSnapshot) {
        MicroTaskSnapshot snap = new MicroTaskSnapshot();
        snap.setSubmission(sub);
        snap.setSeqNo(seqNo);
        snap.setCapturedAt(capturedAt);
        snap.setContentLength(contentLength);
        snap.setDeltaChars(deltaChars);
        snap.setPasteEventsDelta(pasteEventsDelta);
        snap.setMaxPasteCharsDelta(maxPasteCharsDelta);
        snap.setTabSwitchesDelta(tabSwitchesDelta);
        snap.setContentSnapshot(contentSnapshot);
        return microTaskSnapshotRepository.saveAndFlush(snap);
    }
}
