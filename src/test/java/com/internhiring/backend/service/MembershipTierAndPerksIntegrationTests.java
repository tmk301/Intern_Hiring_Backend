package com.internhiring.backend.service;

import com.internhiring.backend.dto.AiJobDraftRequest;
import com.internhiring.backend.dto.AiMicroTaskDraftRequest;
import com.internhiring.backend.dto.AiMicroTaskDraftResponse;
import com.internhiring.backend.dto.ApplyJobRequest;
import com.internhiring.backend.dto.BlindCvFitCheckRequest;
import com.internhiring.backend.dto.BlindCvFitCheckResponse;
import com.internhiring.backend.dto.CompanyResponse;
import com.internhiring.backend.dto.CreateOrderRequest;
import com.internhiring.backend.dto.OrderResponse;
import com.internhiring.backend.dto.RecruiterApplicationRequest;
import com.internhiring.backend.dto.RecruiterBlindDossierResponse;
import com.internhiring.backend.dto.RecruiterJobRequest;
import com.internhiring.backend.dto.RecruiterJobResponse;
import com.internhiring.backend.dto.StartVivaRequest;
import com.internhiring.backend.dto.SubscriptionPlanResponse;
import com.internhiring.backend.dto.UpdateUserRequest;
import com.internhiring.backend.dto.VivaSessionResponse;
import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.BlindCvExtractionSource;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.repository.CandidateBlindCvRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MembershipTierAndPerksIntegrationTests {

    @Autowired private SubscriptionPlanService subscriptionPlanService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private UserService userService;
    @Autowired private WorkAuthenticityService workAuthenticityService;
    @Autowired private BlindCvService blindCvService;
    @Autowired private RecruiterJobService recruiterJobService;
    @Autowired private HiringStudioAiService hiringStudioAiService;
    @Autowired private JobApplicationService jobApplicationService;
    @Autowired private RecruiterApplicationService recruiterApplicationService;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private CandidateBlindCvRepository blindCvRepository;
    @Autowired private WorkAuthenticityProofRepository proofRepository;
    @Autowired private JobApplicationRepository jobApplicationRepository;
    @Autowired private OrderRepository orderRepository;

    @Test
    void seedsFourRoleTieredPlansAndSupportsCandidateToPartnerOnboarding() {
        List<SubscriptionPlanResponse> candidatePlans = subscriptionPlanService.getActivePlans(Role.CANDIDATE);
        List<SubscriptionPlanResponse> recruiterPlans = subscriptionPlanService.getActivePlans(Role.RECRUITER);

        assertThat(candidatePlans).extracting(SubscriptionPlanResponse::getCode)
                .containsExactly("CANDIDATE_MONTHLY", "CANDIDATE_6M");
        assertThat(candidatePlans).extracting(SubscriptionPlanResponse::getPrice)
                .containsExactly(30_000L, 150_000L);

        assertThat(recruiterPlans).extracting(SubscriptionPlanResponse::getCode)
                .containsExactly("PARTNER_6M", "PARTNER_YEARLY");
        assertThat(recruiterPlans).extracting(SubscriptionPlanResponse::getPrice)
                .containsExactly(1_490_000L, 2_490_000L);

        User candidate = saveUser("cand_plan", Role.CANDIDATE, false);
        User recruiter = saveUser("rec_plan", Role.RECRUITER, false);
        User moderator = saveUser("mod_plan", Role.MODERATOR, false);
        User admin = saveUser("adm_plan", Role.ADMIN, false);

        CreateOrderRequest candReq = new CreateOrderRequest();
        candReq.setPlanId(candidatePlans.get(0).getId());
        CreateOrderRequest partnerReq = new CreateOrderRequest();
        partnerReq.setPlanId(recruiterPlans.get(0).getId());

        // Recruiter cannot buy Candidate plan; Moderator & Admin cannot buy commercial plans
        assertThatThrownBy(() -> purchaseService.createOrder(recruiter, candReq))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> purchaseService.createOrder(moderator, partnerReq))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> purchaseService.createOrder(admin, candReq))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> purchaseService.createOrder(admin, partnerReq))
                .isInstanceOf(IllegalArgumentException.class);

        // Candidate cannot set up a company profile before buying a Partner plan
        Map<String, String> companyForm = new LinkedHashMap<>();
        companyForm.put("logoUrl", "https://example.com/logo.png");
        companyForm.put("coverUrl", "https://example.com/cover.png");
        companyForm.put("companyFullName", "Partner Onboarded Co., Ltd");
        companyForm.put("companyDisplayName", "Partner Onboarded");
        companyForm.put("taxCode", "0319991122");
        companyForm.put("billingAddress", "100 Nguyen Hue, District 1, Ho Chi Minh City");
        companyForm.put("companySize", "2 - 10 - 50");
        companyForm.put("companyPhone", "02839991122");
        companyForm.put("addresses", "[{\"detail\":\"100 Nguyen Hue\",\"district\":\"District 1\",\"province\":\"Ho Chi Minh City\",\"isDefault\":true}]");

        assertThatThrownBy(() -> recruiterApplicationService.upsertCompanyProfile(candidate, new RecruiterApplicationRequest(companyForm)))
                .isInstanceOf(AccessDeniedException.class);

        // Candidate buys Partner 6M plan -> fulfilled -> auto-upgraded to RECRUITER + active Partner
        OrderResponse partnerOrderRes = purchaseService.createOrder(candidate, partnerReq);
        assertThat(partnerOrderRes.getAmount()).isEqualTo(1_490_000L);
        Order partnerOrder = orderRepository.findByOrderCode(partnerOrderRes.getOrderCode()).orElseThrow();
        purchaseService.fulfillOrder(partnerOrder, "TX-PARTNER-ONBOARD");

        User upgraded = userRepository.findById(candidate.getId()).orElseThrow();
        assertThat(upgraded.getRole()).isEqualTo(Role.RECRUITER);
        assertThat(upgraded.hasActiveMembership()).isTrue();

        // Still blocked from posting a job until Company profile is filled
        Company dummyCompany = new Company();
        dummyCompany.setCompanyDisplayName("Partner Onboarded");
        assertThatThrownBy(() -> recruiterJobService.createJob(upgraded, validJobReq(dummyCompany, "Backend Intern")))
                .isInstanceOf(IllegalStateException.class);

        // Direct company setup succeeds immediately without admin review -> job posting works
        CompanyResponse savedCompany = recruiterApplicationService.upsertCompanyProfile(
                upgraded, new RecruiterApplicationRequest(companyForm));
        assertThat(savedCompany.companyDisplayName()).isEqualTo("Partner Onboarded");

        Company persistedCompany = companyRepository.findByRecruiterId(upgraded.getId()).orElseThrow();
        RecruiterJobResponse posted = recruiterJobService.createJob(upgraded, validJobReq(persistedCompany, "Backend Intern"));
        assertThat(posted.title()).isEqualTo("Backend Intern");
    }

    @Test
    void enforcesCandidateCvQuotaProofQuotaMockVivaAndAiFitCheck() {
        User freeCandidate = saveUser("cand_free", Role.CANDIDATE, false);
        User memberCandidate = saveUser("cand_member", Role.CANDIDATE, true);

        // 1. CV Quota: Free max 3, Member max 10
        UpdateUserRequest fourCvs = new UpdateUserRequest();
        fourCvs.setCvList(buildCvs(4));
        assertThatThrownBy(() -> userService.updateUser(freeCandidate.getId(), fourCvs))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(userService.updateUser(memberCandidate.getId(), fourCvs).getCvList()).hasSize(4);

        // 2. Mock Viva blocked for Free, allowed for Member
        String snippet = "public class PaymentProcessor { public void handleIdempotentCharge(String key) { /* validates order state and prevents duplicate billing under retry */ } }";
        StartVivaRequest mockReq = new StartVivaRequest(
                ArtifactType.CODE_SNIPPET, null, "Payment Processor", "Java", List.of("Java"), snippet, true);
        assertThatThrownBy(() -> workAuthenticityService.startViva(freeCandidate.getId(), mockReq, null))
                .isInstanceOf(AccessDeniedException.class);

        VivaSessionResponse practiceSession = workAuthenticityService.startViva(memberCandidate.getId(), mockReq, null);
        assertThat(practiceSession.practiceMode()).isTrue();

        // 3. Official Proof Quota: Free max 2
        saveProof(freeCandidate, false, VivaProofStatus.COMPLETED);
        saveProof(freeCandidate, false, VivaProofStatus.COMPLETED);
        StartVivaRequest officialReq = new StartVivaRequest(
                ArtifactType.CODE_SNIPPET, null, "Third Project", "Java", List.of("Java"), snippet, false);
        assertThatThrownBy(() -> workAuthenticityService.startViva(freeCandidate.getId(), officialReq, null))
                .isInstanceOf(IllegalArgumentException.class);

        // 4. AI Fit Check blocked for Free, allowed for Member
        User recruiter = saveUser("rec_fit", Role.RECRUITER, true);
        Company company = saveCompany(recruiter);
        RecruiterJobResponse job = recruiterJobService.createJob(recruiter, validJobReq(company, "Backend Java Intern"));

        saveBlindCv(freeCandidate);
        saveBlindCv(memberCandidate);

        assertThatThrownBy(() -> blindCvService.analyzeJobFit(
                freeCandidate.getId(), new BlindCvFitCheckRequest(job.id(), "vi")))
                .isInstanceOf(AccessDeniedException.class);

        BlindCvFitCheckResponse fit = blindCvService.analyzeJobFit(
                memberCandidate.getId(), new BlindCvFitCheckRequest(job.id(), "vi"));
        assertThat(fit.matchScore()).isBetween(20, 100);
        assertThat(fit.suggestions()).isNotEmpty();

        // 5. Practice proof cannot be used for real job application
        WorkAuthenticityProof completedPractice = saveProof(memberCandidate, true, VivaProofStatus.COMPLETED);
        ApplyJobRequest badApply = new ApplyJobRequest();
        badApply.setAuthenticityProofId(completedPractice.getId());
        assertThatThrownBy(() -> jobApplicationService.applyForJob(job.id(), memberCandidate.getId(), badApply))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enforcesRecruiterQuotasAiMicroTaskAndZeroLeakSideBySideCompare() {
        User freeRecruiter = saveUser("rec_free", Role.RECRUITER, false);
        Company freeCompany = saveCompany(freeRecruiter);

        // 1. Free Recruiter max 3 active visible jobs
        recruiterJobService.createJob(freeRecruiter, validJobReq(freeCompany, "Job 1"));
        recruiterJobService.createJob(freeRecruiter, validJobReq(freeCompany, "Job 2"));
        recruiterJobService.createJob(freeRecruiter, validJobReq(freeCompany, "Job 3"));
        assertThatThrownBy(() -> recruiterJobService.createJob(freeRecruiter, validJobReq(freeCompany, "Job 4")))
                .isInstanceOf(IllegalArgumentException.class);

        // 2. Free Recruiter max 3 AI drafts in 30d
        AiJobDraftRequest draftReq = new AiJobDraftRequest("Tuyển thực tập sinh Backend Java Spring Boot", "vi");
        hiringStudioAiService.generateDraftForRecruiter(freeRecruiter, draftReq);
        hiringStudioAiService.generateDraftForRecruiter(freeRecruiter, draftReq);
        hiringStudioAiService.generateDraftForRecruiter(freeRecruiter, draftReq);
        assertThatThrownBy(() -> hiringStudioAiService.generateDraftForRecruiter(freeRecruiter, draftReq))
                .isInstanceOf(IllegalArgumentException.class);

        // 3. AI Micro-Task blocked for Free, allowed for Partner
        AiMicroTaskDraftRequest mtReq = new AiMicroTaskDraftRequest(
                "Backend Java Intern", "Build REST APIs", List.of("SQL", "Concurrency"), "vi");
        assertThatThrownBy(() -> hiringStudioAiService.generateMicroTaskDraft(freeRecruiter, mtReq))
                .isInstanceOf(AccessDeniedException.class);

        User partnerRecruiter = saveUser("rec_partner", Role.RECRUITER, true);
        Company partnerCompany = saveCompany(partnerRecruiter);
        AiMicroTaskDraftResponse mtResp = hiringStudioAiService.generateMicroTaskDraft(partnerRecruiter, mtReq);
        assertThat(mtResp.title()).isNotBlank();
        assertThat(mtResp.fallbackDefenseQuestion()).isNotBlank();

        // 4. Partner unlimited jobs + Side-by-side Zero-Leak compare
        RecruiterJobResponse job = recruiterJobService.createJob(partnerRecruiter, validJobReq(partnerCompany, "Partner Role"));
        User cand1 = saveUser("cand_cmp1", Role.CANDIDATE, false);
        User cand2 = saveUser("cand_cmp2", Role.CANDIDATE, false);
        saveBlindCv(cand1);
        saveBlindCv(cand2);
        WorkAuthenticityProof p1 = saveProof(cand1, false, VivaProofStatus.COMPLETED);
        WorkAuthenticityProof p2 = saveProof(cand2, false, VivaProofStatus.COMPLETED);

        ApplyJobRequest req1 = new ApplyJobRequest();
        req1.setAuthenticityProofId(p1.getId());
        ApplyJobRequest req2 = new ApplyJobRequest();
        req2.setAuthenticityProofId(p2.getId());
        jobApplicationService.applyForJob(job.id(), cand1.getId(), req1);
        jobApplicationService.applyForJob(job.id(), cand2.getId(), req2);

        List<JobApplication> apps = jobApplicationRepository.findByJobId(job.id());
        assertThat(apps).hasSize(2);
        List<Long> ids = apps.stream().map(JobApplication::getId).toList();

        List<RecruiterBlindDossierResponse> compared = recruiterApplicationService.compareApplicationDossiers(
                job.id(), ids, partnerRecruiter.getId());
        assertThat(compared).hasSize(2);
        assertThat(compared).allSatisfy(d -> {
            assertThat(d.unmasked()).isFalse();
            assertThat(d.applicantName()).isNull();
            assertThat(d.applicantEmail()).isNull();
            assertThat(d.anonymousCode()).startsWith("CAND-");
        });
    }

    private User saveUser(String prefix, Role role, boolean activeMember) {
        User u = new User();
        u.setSupabaseId(UUID.randomUUID());
        u.setEmail(prefix + "_" + UUID.randomUUID().toString().substring(0, 6) + "@test.local");
        u.setFirstName("Test");
        u.setLastName(prefix);
        u.setRole(role);
        u.setTrusted(true);
        u.setMember(activeMember);
        u.setMemberExpireAt(activeMember ? LocalDateTime.now().plusDays(60) : null);
        return userRepository.saveAndFlush(u);
    }

    private Company saveCompany(User recruiter) {
        Company c = new Company();
        c.setRecruiter(recruiter);
        c.setLogoUrl("https://example.com/logo.png");
        c.setCoverUrl("https://example.com/cover.png");
        c.setCompanyFullName("Partner Corp " + recruiter.getId());
        c.setCompanyDisplayName("Partner Corp");
        c.setTaxCode("031" + (1000000 + recruiter.getId()));
        c.setBillingAddress("100 Nguyen Hue, District 1, Ho Chi Minh City");
        c.setCompanySize("50-100");
        c.setCompanyPhone("02812345678");
        c.setAddresses("[{\"detail\":\"100 Nguyen Hue\",\"district\":\"District 1\",\"province\":\"Ho Chi Minh City\",\"isDefault\":true}]");
        return companyRepository.saveAndFlush(c);
    }

    private RecruiterJobRequest validJobReq(Company company, String title) {
        return new RecruiterJobRequest(
                title,
                company.getCompanyDisplayName(),
                "HR",
                "100 Nguyen Hue, District 1, Ho Chi Minh City",
                "Internship",
                "5m-10m",
                "VND",
                "Hybrid",
                "no-experience",
                LocalDate.now().plusDays(30),
                "Build Spring Boot REST APIs and PostgreSQL queries.",
                5,
                true,
                null,
                BlindScreeningMode.BLIND_CV_WITH_VIVA,
                List.of("Java", "SQL", "Problem Solving")
        );
    }

    private List<CvItem> buildCvs(int count) {
        List<CvItem> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            CvItem item = new CvItem();
            item.setId("cv-" + i);
            item.setName("resume_" + i + ".pdf");
            item.setUrl("https://example.com/cv_" + i + ".pdf");
            item.setIsDefault(i == 0);
            list.add(item);
        }
        return list;
    }

    private void saveBlindCv(User user) {
        CandidateBlindCv cv = new CandidateBlindCv();
        cv.setUser(user);
        cv.setHeadlineRole("Backend Java Intern");
        cv.setSummaryBlind("Built REST APIs with Java and PostgreSQL");
        cv.setSkillsJson("[\"Java\",\"Spring Boot\",\"PostgreSQL\"]");
        cv.setProjectsJson("[]");
        cv.setExperienceJson("[]");
        cv.setAchievementsJson("[]");
        cv.setSpokenLanguagesJson("[\"English\"]");
        cv.setRedactedItemsJson("[]");
        cv.setRedactedCount(3);
        cv.setExtractionSource(BlindCvExtractionSource.DETERMINISTIC_PARSER);
        cv.setActive(true);
        blindCvRepository.saveAndFlush(cv);
    }

    private WorkAuthenticityProof saveProof(User user, boolean practice, VivaProofStatus status) {
        WorkAuthenticityProof p = new WorkAuthenticityProof();
        p.setUser(user);
        p.setArtifactType(ArtifactType.CODE_SNIPPET);
        p.setBlindTitle("Anonymous Project " + UUID.randomUUID().toString().substring(0, 4));
        p.setPractice(practice);
        p.setStatus(status);
        p.setAuthenticityScore(86);
        p.setStartedAt(LocalDateTime.now().minusMinutes(5));
        p.setCompletedAt(LocalDateTime.now());
        return proofRepository.saveAndFlush(p);
    }
}
