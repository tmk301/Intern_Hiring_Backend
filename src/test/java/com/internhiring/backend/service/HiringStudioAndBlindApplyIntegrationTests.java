package com.internhiring.backend.service;

import com.internhiring.backend.dto.AiJobDraftRequest;
import com.internhiring.backend.dto.AiJobDraftResponse;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.RecruiterBlindDossierResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.dto.UpdateRubricScoreRequest;
import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.AuthenticationVerdict;
import com.internhiring.backend.entity.BlindCvExtractionSource;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.repository.CandidateBlindCvRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class HiringStudioAndBlindApplyIntegrationTests {

    @Autowired
    private HiringStudioAiService hiringStudioAiService;

    @Autowired
    private RecruiterJobService recruiterJobService;

    @Autowired
    private JobApplicationService jobApplicationService;

    @Autowired
    private RecruiterApplicationService recruiterApplicationService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobApplicationRepository jobApplicationRepository;

    @Autowired
    private CandidateBlindCvRepository blindCvRepository;

    @Autowired
    private WorkAuthenticityProofRepository proofRepository;

    @Test
    void aiDraftCreatesJobWithBlindCvWithVivaSupportsOneClickMultiJobApplyAndRubricScoring() {
        // 1. AI Draft (offline deterministic template in test profile)
        AiJobDraftResponse draft = hiringStudioAiService.generateDraft(
                new AiJobDraftRequest("Tuyển thực tập sinh Backend Java Spring Boot làm việc Hybrid", "vi"));
        assertThat(draft.blindScreeningMode()).isEqualTo(BlindScreeningMode.BLIND_CV_WITH_VIVA);
        assertThat(draft.evaluationFocusTags()).isNotEmpty();
        assertThat(draft.workMode()).isEqualTo("Hybrid");
        assertThat(draft.slaDays()).isBetween(3, 14);

        // 2. Create trusted recruiter + approved company
        User recruiter = saveUser("studio_rec", Role.RECRUITER, true);
        Company company = new Company();
        company.setRecruiter(recruiter);
        company.setLogoUrl("https://example.com/logo.png");
        company.setCoverUrl("https://example.com/cover.png");
        company.setCompanyFullName("Studio Tech Corp");
        company.setCompanyDisplayName("Studio Tech");
        company.setTaxCode("0319998888");
        company.setBillingAddress("100 Nguyen Hue, District 1, Ho Chi Minh City");
        company.setCompanySize("50-100");
        company.setCompanyPhone("02812345678");
        company.setAddresses("[{\"detail\":\"100 Nguyen Hue\",\"district\":\"District 1\",\"province\":\"Ho Chi Minh City\",\"isDefault\":true}]");
        companyRepository.saveAndFlush(company);

        // Create Job 1 (BLIND_CV_WITH_VIVA) and Job 2 (BLIND_CV_ONLY) — neither requires JobMicroTask
        RecruiterJobResponse job1Resp = recruiterJobService.createJob(recruiter, new RecruiterJobRequest(
                draft.title(),
                "Studio Tech",
                "Recruiter HR",
                "100 Nguyen Hue, District 1, Ho Chi Minh City",
                draft.jobType(),
                draft.salaryRange(),
                draft.currency(),
                draft.workMode(),
                draft.experience(),
                LocalDate.now().plusDays(30),
                draft.description(),
                5,
                true,
                null,
                BlindScreeningMode.BLIND_CV_WITH_VIVA,
                draft.evaluationFocusTags()
        ));
        RecruiterJobResponse job2Resp = recruiterJobService.createJob(recruiter, new RecruiterJobRequest(
                "Backend Intern (Blind CV Only)",
                "Studio Tech",
                "Recruiter HR",
                "100 Nguyen Hue, District 1, Ho Chi Minh City",
                "Internship",
                "under-5m",
                "VND",
                "Remote",
                "no-experience",
                LocalDate.now().plusDays(30),
                "Build microservices cleanly.",
                7,
                true,
                null,
                BlindScreeningMode.BLIND_CV_ONLY,
                List.of("API Design", "SQL")
        ));

        assertThat(job1Resp.blindModeEnabled()).isTrue();
        assertThat(job1Resp.blindScreeningMode()).isEqualTo(BlindScreeningMode.BLIND_CV_WITH_VIVA);
        assertThat(job1Resp.evaluationFocusTags()).containsAll(draft.evaluationFocusTags());
        assertThat(job2Resp.blindScreeningMode()).isEqualTo(BlindScreeningMode.BLIND_CV_ONLY);

        // 3. Candidate creates 1 Blind CV + 1 Verified Work Proof and 1-Click applies to BOTH jobs
        User candidate = saveUser("studio_cand", Role.CANDIDATE, false);

        CandidateBlindCv blindCv = new CandidateBlindCv();
        blindCv.setUser(candidate);
        blindCv.setHeadlineRole("Backend Java Intern");
        blindCv.setSummaryBlind("Built REST APIs with Spring Boot.");
        blindCv.setSkillsJson("[\"Java\",\"Spring Boot\",\"PostgreSQL\"]");
        blindCv.setSourceCvUrl("https://hpcftizswcxosgcjoegt.supabase.co/storage/v1/object/public/cv/cand/cv.pdf");
        blindCv.setExtractionSource(BlindCvExtractionSource.DETERMINISTIC_PARSER);
        blindCv.setRedactedCount(5);
        blindCv.setActive(true);
        blindCv = blindCvRepository.saveAndFlush(blindCv);

        WorkAuthenticityProof proof = new WorkAuthenticityProof();
        proof.setUser(candidate);
        proof.setArtifactType(ArtifactType.GITHUB_REPO);
        proof.setOriginalUrl("https://github.com/realstudent/spring-shop");
        proof.setOriginalTitle("realstudent/spring-shop");
        proof.setBlindTitle("Verified Repository Architecture (Java)");
        proof.setAnonymousArchitectureDigest("## Digest\nClean Spring architecture");
        proof.setStatus(VivaProofStatus.COMPLETED);
        proof.setAuthenticityScore(88);
        proof.setVerdict(AuthenticationVerdict.VERIFIED_AUTHOR);
        proof.setStartedAt(LocalDateTime.now().minusMinutes(5));
        proof.setCompletedAt(LocalDateTime.now());
        proof = proofRepository.saveAndFlush(proof);

        // 1-Click Apply Job 1 (with proof) and Job 2 (reusing same passport!)
        jobApplicationService.applyForJob(job1Resp.id(), candidate.getId(), new ApplyJobRequest(null, proof.getId()));
        jobApplicationService.applyForJob(job2Resp.id(), candidate.getId(), new ApplyJobRequest(null, proof.getId()));

        JobApplication app1 = jobApplicationRepository.findByJobIdAndApplicantId(job1Resp.id(), candidate.getId()).orElseThrow();
        JobApplication app2 = jobApplicationRepository.findByJobIdAndApplicantId(job2Resp.id(), candidate.getId()).orElseThrow();

        assertThat(app1.getStatus()).isEqualTo(JobApplicationStatus.BLIND_REVIEW);
        assertThat(app1.isBlind()).isTrue();
        assertThat(app1.getAnonymousCode()).startsWith("CAND-");
        assertThat(app1.getSlaDeadlineAt()).isNotNull();
        assertThat(app2.getStatus()).isEqualTo(JobApplicationStatus.BLIND_REVIEW);

        // 4. Recruiter scores rubric & checks Zero-Leak dossier
        RecruiterBlindDossierResponse updated = recruiterApplicationService.updateRubricScores(
                job1Resp.id(),
                app1.getId(),
                new UpdateRubricScoreRequest(Map.of("API & Architecture", 90, "Code Ownership", 95), "Strong ownership"),
                recruiter.getId()
        );
        assertThat(updated.unmasked()).isFalse();
        assertThat(updated.applicantEmail()).isNull();
        assertThat(updated.appliedCvUrl()).isNull();
        assertThat(updated.authenticityProof().originalUrl()).isNull();
        assertThat(updated.rubricScores()).containsEntry("API & Architecture", 90);
        assertThat(updated.rubricNote()).isEqualTo("Strong ownership");
    }

    private User saveUser(String prefix, Role role, boolean trusted) {
        User u = new User();
        u.setSupabaseId(UUID.randomUUID());
        u.setEmail(prefix + "_" + UUID.randomUUID().toString().substring(0, 6) + "@test.local");
        u.setFirstName("Test");
        u.setLastName(prefix);
        u.setRole(role);
        u.setTrusted(trusted);
        return userRepository.saveAndFlush(u);
    }
}
