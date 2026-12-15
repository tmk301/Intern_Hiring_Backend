package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.dto.RecruiterBlindDossierResponse;
import com.internhiring.backend.dto.StartVivaRequest;
import com.internhiring.backend.dto.SubmitVivaAnswerRequest;
import com.internhiring.backend.dto.VivaSessionResponse;
import com.internhiring.backend.entity.ArtifactType;
import com.internhiring.backend.entity.AuthenticationVerdict;
import com.internhiring.backend.entity.BlindScreeningMode;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobApplication;
import com.internhiring.backend.entity.JobApplicationStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.VivaProofStatus;
import com.internhiring.backend.entity.VivaQuestionSource;
import com.internhiring.backend.entity.WorkAuthenticityProof;
import com.internhiring.backend.entity.WorkVivaTurn;
import com.internhiring.backend.repository.CategoryOptionRepository;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.JobApplicationRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.MicroTaskSubmissionRepository;
import com.internhiring.backend.repository.RecruiterApplicationRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.WorkAuthenticityProofRepository;
import com.internhiring.backend.repository.WorkVivaTurnRepository;
import com.internhiring.backend.util.Translator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GitHubRepoAnalyzerAndVivaServiceTests {

    private static final String GITHUB_API = "https://api.github.com";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @BeforeAll
    static void initTranslator() {
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasenames("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messageSource.setUseCodeAsDefaultMessage(true);
        new Translator(messageSource);
    }

    @BeforeEach
    void setLocale() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
    }

    @AfterEach
    void clearLocale() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    void githubRepoAnalyzerScrubsOwnerRepoPiiAndCachesForFifteenMinutes() throws Exception {
        RestClient.Builder ghBuilder = RestClient.builder().baseUrl(GITHUB_API);
        MockRestServiceServer ghServer = MockRestServiceServer.bindTo(ghBuilder).build();

        String javaCode = """
                // Author: minhkhoi_dev (HCMUT) - https://github.com/minhkhoi_dev/order-engine
                public class OrderPaymentService {
                    public void processOrderWithIdempotencyKey(String key) {
                        // Uses pessimistic lock on orders table to prevent double charge
                    }
                }
                """;
        String encodedCode = Base64.getEncoder().encodeToString(javaCode.getBytes(StandardCharsets.UTF_8));

        ghServer.expect(requestTo(GITHUB_API + "/repos/minhkhoi_dev/order-engine"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "private", false,
                        "default_branch", "main",
                        "language", "Java",
                        "description", "Order engine by minhkhoi_dev at HCMUT"
                )), MediaType.APPLICATION_JSON));

        ghServer.expect(requestTo(GITHUB_API + "/repos/minhkhoi_dev/order-engine/git/trees/main?recursive=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "tree", List.of(
                                Map.of("path", "src/main/java/OrderPaymentService.java", "type", "blob", "size", 800),
                                Map.of("path", "node_modules/ignored.js", "type", "blob", "size", 500)
                        )
                )), MediaType.APPLICATION_JSON));

        ghServer.expect(requestTo(GITHUB_API + "/repos/minhkhoi_dev/order-engine/contents/src/main/java/OrderPaymentService.java?ref=main"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(OBJECT_MAPPER.writeValueAsString(Map.of(
                        "encoding", "base64",
                        "content", encodedCode
                )), MediaType.APPLICATION_JSON));

        Clock fixedClock = Clock.fixed(LocalDateTime.of(2026, 10, 1, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        GitHubRepoAnalyzerService analyzer = new GitHubRepoAnalyzerService(
                ghBuilder.build(), OBJECT_MAPPER, new CvBiasScrubber(), "", 6, 3500, 15, fixedClock);

        User candidate = new User();
        candidate.setFirstName("Minh Khoi");
        candidate.setLastName("Nguyen");

        GitHubRepoAnalyzerService.AnalyzedRepoArtifact first =
                analyzer.analyzeRepo("https://github.com/minhkhoi_dev/order-engine", candidate);
        // Second call within 15 minutes must hit cache (0 additional HTTP calls)
        GitHubRepoAnalyzerService.AnalyzedRepoArtifact cached =
                analyzer.analyzeRepo("https://github.com/minhkhoi_dev/order-engine", candidate);

        ghServer.verify();
        assertThat(first.blindTitle()).doesNotContain("minhkhoi_dev").doesNotContain("order-engine");
        assertThat(first.anonymousArchitectureDigest())
                .doesNotContain("minhkhoi_dev")
                .doesNotContain("order-engine")
                .doesNotContain("HCMUT")
                .contains("OrderPaymentService.java");
        assertThat(cached.analyzedFileCount()).isEqualTo(1);
    }

    @Test
    void threeTurnVivaScoresAuthenticAuthorHighFlagsSuspiciousTelemetryAndEnforcesZeroLeakDossier() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 9, 0, 0);
        Clock fixedClock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

        WorkAuthenticityProofRepository proofRepo = mock(WorkAuthenticityProofRepository.class);
        WorkVivaTurnRepository turnRepo = mock(WorkVivaTurnRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        GitHubRepoAnalyzerService ghAnalyzer = mock(GitHubRepoAnalyzerService.class);
        PdfTextExtractorService pdfExtractor = mock(PdfTextExtractorService.class);
        CvBiasScrubber scrubber = new CvBiasScrubber();

        WorkAuthenticityService vivaService = new WorkAuthenticityService(
                proofRepo, turnRepo, userRepo, appRepo, ghAnalyzer, pdfExtractor, scrubber,
                OBJECT_MAPPER, null, false, "", "gemini-2.5-flash", 65L, fixedClock);

        User candidate = new User();
        candidate.setId(50L);
        candidate.setFirstName("Bao");
        candidate.setLastName("Tran");
        candidate.setEmail("bao.tran@example.com");
        candidate.setPhoneNumber("0988777666");
        candidate.setRole(Role.CANDIDATE);

        when(userRepo.findById(50L)).thenReturn(Optional.of(candidate));
        when(ghAnalyzer.analyzeRepo(eq("https://github.com/baotran/payment-core"), eq(candidate)))
                .thenReturn(new GitHubRepoAnalyzerService.AnalyzedRepoArtifact(
                        "https://github.com/baotran/payment-core",
                        "baotran/payment-core",
                        "Verified Repository Architecture (Java)",
                        List.of("Java", "PostgreSQL"),
                        "## Anonymous Digest\n- Core module: OrderPaymentService",
                        "public class OrderPaymentService { void processIdempotencyLock() { /* pessimistic lock and retry backoff */ } }",
                        2
                ));

        List<WorkVivaTurn> storedTurns = new ArrayList<>();
        AtomicLong turnIdSeq = new AtomicLong(1);
        final WorkAuthenticityProof[] storedProof = new WorkAuthenticityProof[1];

        when(proofRepo.save(any(WorkAuthenticityProof.class))).thenAnswer(inv -> {
            WorkAuthenticityProof p = inv.getArgument(0);
            if (p.getId() == null) p.setId(900L);
            storedProof[0] = p;
            return p;
        });
        when(proofRepo.findByIdAndUserId(900L, 50L)).thenAnswer(inv -> Optional.ofNullable(storedProof[0]));
        when(turnRepo.save(any(WorkVivaTurn.class))).thenAnswer(inv -> {
            WorkVivaTurn t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(turnIdSeq.getAndIncrement());
                storedTurns.add(t);
            }
            return t;
        });
        when(turnRepo.findByProofIdOrderByTurnNumberAsc(900L)).thenAnswer(inv -> List.copyOf(storedTurns));
        when(turnRepo.findByProofIdAndTurnNumber(eq(900L), any())).thenAnswer(inv -> {
            int num = inv.getArgument(1);
            return storedTurns.stream().filter(t -> t.getTurnNumber() == num).findFirst();
        });

        // Start Viva -> Turn 1
        VivaSessionResponse start = vivaService.startViva(
                50L,
                new StartVivaRequest(ArtifactType.GITHUB_REPO, "https://github.com/baotran/payment-core", null, null, null, null),
                null
        );
        assertThat(start.status()).isEqualTo(VivaProofStatus.IN_VIVA);
        assertThat(start.currentTurn()).isEqualTo(1);
        assertThat(start.currentQuestion().questionSource()).isEqualTo(VivaQuestionSource.STRUCTURAL_FALLBACK);
        assertThat(start.currentQuestion().referencePath()).isNotBlank();
        assertThat(start.currentQuestion().referenceExcerpt()).contains("OrderPaymentService");

        // Turn 1 -> Turn 2
        VivaSessionResponse afterT1 = vivaService.submitTurnAnswer(50L, 900L, new SubmitVivaAnswerRequest(
                "In OrderPaymentService I chose processIdempotencyLock with a pessimistic lock so concurrent checkout retries never double charge.",
                3200L, 0, 0, 0, 0, 0.42));
        assertThat(afterT1.currentTurn()).isEqualTo(2);

        // Turn 2 -> Turn 3
        VivaSessionResponse afterT2 = vivaService.submitTurnAnswer(50L, 900L, new SubmitVivaAnswerRequest(
                "Under 10x traffic the database row lock in OrderPaymentService can contend, so I combine an idempotency unique index with retry backoff.",
                4100L, 0, 0, 0, 0, 0.48));
        assertThat(afterT2.currentTurn()).isEqualTo(3);

        // Turn 3 -> COMPLETED VERIFIED_AUTHOR
        VivaSessionResponse done = vivaService.submitTurnAnswer(50L, 900L, new SubmitVivaAnswerRequest(
                "I debugged a deadlock in processIdempotencyLock by enforcing deterministic lock ordering before updating ledger balances.",
                3800L, 0, 0, 0, 0, 0.45));
        assertThat(done.status()).isEqualTo(VivaProofStatus.COMPLETED);
        assertThat(done.authenticityScore()).isGreaterThanOrEqualTo(75);
        assertThat(done.verdict()).isEqualTo(AuthenticationVerdict.VERIFIED_AUTHOR);
        assertThat(done.authenticityFlags()).isEmpty();

        // Deletion blocked when attached to an open application
        when(appRepo.existsByAuthenticityProofIdAndStatusIn(eq(900L), anyCollection())).thenReturn(true);
        assertThatThrownBy(() -> vivaService.deleteProof(50L, 900L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("attached to an open application");

        // Verify Recruiter Dossier Zero-Leak BEFORE SHORTLISTED and full unmask AFTER SHORTLISTED
        JobRepository jobRepo = mock(JobRepository.class);
        BlindCvService blindCvService = new BlindCvService(null, null, null, scrubber, OBJECT_MAPPER, null, false, "", "gemini-2.5-flash");
        RecruiterApplicationService recruiterService = new RecruiterApplicationService(
                mock(RecruiterApplicationRepository.class),
                mock(CompanyRepository.class),
                userRepo,
                appRepo,
                jobRepo,
                mock(NotificationService.class),
                mock(EmailService.class),
                OBJECT_MAPPER,
                mock(RecruiterFormFieldService.class),
                mock(SlaMetricsService.class),
                mock(CategoryOptionRepository.class),
                mock(MicroTaskSubmissionRepository.class),
                blindCvService,
                vivaService,
                null
        );

        Job job = new Job();
        job.setId(300L);
        job.setTitle("Backend Intern");
        job.setBlindModeEnabled(true);
        job.setBlindScreeningMode(BlindScreeningMode.BLIND_CV_WITH_VIVA);

        CandidateBlindCv blindCv = new CandidateBlindCv();
        blindCv.setId(400L);
        blindCv.setHeadlineRole("Backend Intern");
        blindCv.setSourceCvUrl("https://hpcftizswcxosgcjoegt.supabase.co/storage/v1/object/public/cv/secret.pdf");
        blindCv.setSourceFileName("bao_tran_cv.pdf");
        blindCv.setRedactedCount(6);

        JobApplication app = new JobApplication();
        app.setId(500L);
        app.setJob(job);
        app.setApplicant(candidate);
        app.setAnonymousCode("CAND-112233");
        app.setBlind(true);
        app.setStatus(JobApplicationStatus.BLIND_REVIEW);
        app.setAppliedCvUrl("https://hpcftizswcxosgcjoegt.supabase.co/storage/v1/object/public/cv/secret.pdf");
        app.setBlindCv(blindCv);
        app.setAuthenticityProof(storedProof[0]);

        when(jobRepo.findByIdAndRecruiterIdAndDeletedAtIsNull(300L, 10L)).thenReturn(Optional.of(job));
        when(appRepo.findById(500L)).thenReturn(Optional.of(app));

        // Masked before shortlist
        RecruiterBlindDossierResponse masked = recruiterService.getApplicationDossier(300L, 500L, 10L);
        assertThat(masked.unmasked()).isFalse();
        assertThat(masked.applicantName()).isNull();
        assertThat(masked.applicantEmail()).isNull();
        assertThat(masked.appliedCvUrl()).isNull();
        assertThat(masked.authenticityProof().originalUrl()).isNull();
        assertThat(masked.authenticityProof().originalTitle()).isNull();
        assertThat(masked.blindCv().sourceFileName()).isNull();

        // Unmasked after shortlist
        app.setStatus(JobApplicationStatus.SHORTLISTED);
        app.setUnmaskedAt(now.plusHours(1));
        RecruiterBlindDossierResponse unmasked = recruiterService.getApplicationDossier(300L, 500L, 10L);
        assertThat(unmasked.unmasked()).isTrue();
        assertThat(unmasked.applicantEmail()).isEqualTo("bao.tran@example.com");
        assertThat(unmasked.appliedCvUrl()).endsWith("/secret.pdf");
        assertThat(unmasked.authenticityProof().originalUrl()).isEqualTo("https://github.com/baotran/payment-core");
    }

    @Test
    void genericExternalChatbotAnswersAndAltTabPasteScoreLowAndFlagSuspicious() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 10, 0, 0);
        Clock fixedClock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

        WorkAuthenticityProofRepository proofRepo = mock(WorkAuthenticityProofRepository.class);
        WorkVivaTurnRepository turnRepo = mock(WorkVivaTurnRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        GitHubRepoAnalyzerService ghAnalyzer = mock(GitHubRepoAnalyzerService.class);
        PdfTextExtractorService pdfExtractor = mock(PdfTextExtractorService.class);
        CvBiasScrubber scrubber = new CvBiasScrubber();

        WorkAuthenticityService vivaService = new WorkAuthenticityService(
                proofRepo, turnRepo, userRepo, appRepo, ghAnalyzer, pdfExtractor, scrubber,
                OBJECT_MAPPER, null, false, "", "gemini-2.5-flash", 95L, fixedClock);

        User candidate = new User();
        candidate.setId(51L);
        candidate.setFirstName("Minh");
        candidate.setLastName("Le");
        candidate.setEmail("minh.le@example.com");
        candidate.setRole(Role.CANDIDATE);

        when(userRepo.findById(51L)).thenReturn(Optional.of(candidate));
        when(ghAnalyzer.analyzeRepo(eq("https://github.com/minhle/payment-core"), eq(candidate)))
                .thenReturn(new GitHubRepoAnalyzerService.AnalyzedRepoArtifact(
                        "https://github.com/minhle/payment-core",
                        "minhle/payment-core",
                        "Verified Repository Architecture (Java)",
                        List.of("Java", "PostgreSQL"),
                        "## Anonymous Digest\n- Core module: OrderPaymentService",
                        "public class OrderPaymentService {\n  void processIdempotencyLock(String orderKey) {\n    // acquires pessimistic row lock and retries with exponential backoff\n  }\n  void reconcileLedgerBalance() {\n    // deterministic lock ordering prevents deadlocks\n  }\n}",
                        2
                ));

        // Scenario A: Polished generic external-chatbot essay typed cleanly (no paste/tab switch)
        List<WorkVivaTurn> genericTurns = new ArrayList<>();
        AtomicLong turnSeq = new AtomicLong(100);
        final WorkAuthenticityProof[] proofHolder = new WorkAuthenticityProof[1];

        when(proofRepo.save(any(WorkAuthenticityProof.class))).thenAnswer(inv -> {
            WorkAuthenticityProof p = inv.getArgument(0);
            if (p.getId() == null) p.setId(901L);
            proofHolder[0] = p;
            return p;
        });
        when(proofRepo.findByIdAndUserId(901L, 51L)).thenAnswer(inv -> Optional.ofNullable(proofHolder[0]));
        when(turnRepo.save(any(WorkVivaTurn.class))).thenAnswer(inv -> {
            WorkVivaTurn t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(turnSeq.getAndIncrement());
                genericTurns.add(t);
            }
            return t;
        });
        when(turnRepo.findByProofIdOrderByTurnNumberAsc(901L)).thenAnswer(inv -> List.copyOf(genericTurns));
        when(turnRepo.findByProofIdAndTurnNumber(eq(901L), any())).thenAnswer(inv -> {
            int num = inv.getArgument(1);
            return genericTurns.stream().filter(t -> t.getTurnNumber() == num).findFirst();
        });

        vivaService.startViva(
                51L,
                new StartVivaRequest(ArtifactType.GITHUB_REPO, "https://github.com/minhle/payment-core", null, null, null, null),
                null
        );

        String genericEssay1 = "Here is the breakdown:\n1. **Separation of Concerns**: Keeping business logic cleanly separated improves maintainability and testability.\n2. **Scalability**: It allows teams to extend modules independently while reducing coupling.";
        String genericEssay2 = "To handle high concurrency at scale, here are best practices:\n- **Horizontal Scaling**: Add load balancers and caching layers like Redis.\n- **Observability**: Monitor latency metrics and set up alerts.";
        String genericEssay3 = "In summary, debugging production issues requires structured logging:\n1. **Reproduce locally**: Write unit tests for edge cases.\n2. **Root cause analysis**: Check logs and trace requests end to end.";

        vivaService.submitTurnAnswer(51L, 901L, new SubmitVivaAnswerRequest(genericEssay1, 4500L, 0, 0, 0, 0, 0.50));
        vivaService.submitTurnAnswer(51L, 901L, new SubmitVivaAnswerRequest(genericEssay2, 4200L, 0, 0, 0, 0, 0.48));
        VivaSessionResponse genericDone = vivaService.submitTurnAnswer(
                51L, 901L, new SubmitVivaAnswerRequest(genericEssay3, 4100L, 0, 0, 0, 0, 0.52));

        assertThat(genericDone.status()).isEqualTo(VivaProofStatus.COMPLETED);
        assertThat(genericDone.authenticityScore()).isLessThanOrEqualTo(38);
        assertThat(genericDone.authenticityFlags()).contains(WorkAuthenticityService.FLAG_GENERIC_UNGROUNDED_ANSWER);
        assertThat(genericDone.verdict()).isIn(
                AuthenticationVerdict.NEEDS_LIVE_CHECK,
                AuthenticationVerdict.SUSPICIOUS_ASSISTANCE
        );

        // Scenario B: Alt-tab + paste into Viva must be hard-capped <= 32 and flagged SUSPICIOUS_ASSISTANCE
        List<WorkVivaTurn> cheatTurns = new ArrayList<>();
        final WorkAuthenticityProof[] cheatProofHolder = new WorkAuthenticityProof[1];

        when(proofRepo.save(any(WorkAuthenticityProof.class))).thenAnswer(inv -> {
            WorkAuthenticityProof p = inv.getArgument(0);
            if (p.getId() == null) p.setId(902L);
            cheatProofHolder[0] = p;
            return p;
        });
        when(proofRepo.findByIdAndUserId(902L, 51L)).thenAnswer(inv -> Optional.ofNullable(cheatProofHolder[0]));
        when(turnRepo.save(any(WorkVivaTurn.class))).thenAnswer(inv -> {
            WorkVivaTurn t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(turnSeq.getAndIncrement());
                cheatTurns.add(t);
            }
            return t;
        });
        when(turnRepo.findByProofIdOrderByTurnNumberAsc(902L)).thenAnswer(inv -> List.copyOf(cheatTurns));
        when(turnRepo.findByProofIdAndTurnNumber(eq(902L), any())).thenAnswer(inv -> {
            int num = inv.getArgument(1);
            return cheatTurns.stream().filter(t -> t.getTurnNumber() == num).findFirst();
        });

        vivaService.startViva(
                51L,
                new StartVivaRequest(ArtifactType.GITHUB_REPO, "https://github.com/minhle/payment-core", null, null, null, null),
                null
        );

        vivaService.submitTurnAnswer(51L, 902L, new SubmitVivaAnswerRequest(
                "In OrderPaymentService I chose processIdempotencyLock with pessimistic row lock so concurrent retries do not double charge.",
                18000L, 180, 1, 1, 0, 0.95));
        vivaService.submitTurnAnswer(51L, 902L, new SubmitVivaAnswerRequest(
                "Under 10x traffic processIdempotencyLock retries with exponential backoff and unique index.",
                12000L, 95, 1, 1, 0, 0.92));
        VivaSessionResponse cheatDone = vivaService.submitTurnAnswer(51L, 902L, new SubmitVivaAnswerRequest(
                "I fixed deadlocks in reconcileLedgerBalance using deterministic lock ordering.",
                11000L, 80, 1, 1, 0, 0.94));

        assertThat(cheatDone.status()).isEqualTo(VivaProofStatus.COMPLETED);
        assertThat(cheatDone.authenticityScore()).isLessThanOrEqualTo(32);
        assertThat(cheatDone.verdict()).isEqualTo(AuthenticationVerdict.SUSPICIOUS_ASSISTANCE);
        assertThat(cheatDone.authenticityFlags()).contains(WorkAuthenticityService.FLAG_LARGE_PASTE_IN_VIVA);
    }

    @Test
    void testModeAllowsContentBenchmarkWhileProductionIgnoresBypassFlag() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 5, 10, 0, 0);
        Clock fixedClock = Clock.fixed(now.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

        WorkAuthenticityProofRepository proofRepo = mock(WorkAuthenticityProofRepository.class);
        WorkVivaTurnRepository turnRepo = mock(WorkVivaTurnRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        JobApplicationRepository appRepo = mock(JobApplicationRepository.class);
        GitHubRepoAnalyzerService repoAnalyzer = mock(GitHubRepoAnalyzerService.class);
        PdfTextExtractorService pdfExtractor = mock(PdfTextExtractorService.class);

        User candidate = new User();
        candidate.setId(52L);
        candidate.setRole(Role.CANDIDATE);
        candidate.setFirstName("Bao");
        candidate.setLastName("Tran");
        when(userRepo.findById(52L)).thenReturn(Optional.of(candidate));

        String sampleCode = """
                === FILE: src/main/java/OrderPaymentService.java ===
                public class OrderPaymentService {
                    @Transactional
                    public Receipt processIdempotencyLock(String idempotencyKey, BigDecimal amount) {
                        if (ledgerRepository.existsByIdempotencyKey(idempotencyKey)) {
                            throw new DuplicateChargeException("Duplicate payment prevented");
                        }
                        OrderEntity locked = orderRepository.findForUpdateByKey(idempotencyKey);
                        reconcileLedgerBalance(locked, amount);
                        return ledgerRepository.save(Receipt.of(locked, amount));
                    }
                }
                """;
        when(repoAnalyzer.analyzeRepo(eq("https://github.com/baotran/pay-bench"), any(User.class)))
                .thenReturn(new GitHubRepoAnalyzerService.AnalyzedRepoArtifact(
                        "https://github.com/baotran/pay-bench",
                        "baotran/pay-bench",
                        "Verified Repository Architecture (Java)",
                        List.of("Java"),
                        "## Digest",
                        sampleCode,
                        1
                ));

        WorkAuthenticityService vivaService = new WorkAuthenticityService(
                proofRepo, turnRepo, userRepo, appRepo, repoAnalyzer, pdfExtractor,
                new CvBiasScrubber(), OBJECT_MAPPER, null, false, "", "gemini-2.5-flash", 90L, fixedClock
        );

        AtomicLong turnSeq = new AtomicLong(600L);

        // 1. TEST_MODE=true + ignoreTelemetryPenalties=true: pasted code-grounded answer scores high (no paste cap!)
        vivaService.setTestMode(true);
        List<WorkVivaTurn> benchTurns = new ArrayList<>();
        final WorkAuthenticityProof[] benchProofHolder = new WorkAuthenticityProof[1];
        when(proofRepo.save(any(WorkAuthenticityProof.class))).thenAnswer(inv -> {
            WorkAuthenticityProof p = inv.getArgument(0);
            if (p.getId() == null) p.setId(910L);
            benchProofHolder[0] = p;
            return p;
        });
        when(proofRepo.findByIdAndUserId(910L, 52L)).thenAnswer(inv -> Optional.ofNullable(benchProofHolder[0]));
        when(turnRepo.save(any(WorkVivaTurn.class))).thenAnswer(inv -> {
            WorkVivaTurn t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(turnSeq.getAndIncrement());
                benchTurns.add(t);
            }
            return t;
        });
        when(turnRepo.findByProofIdOrderByTurnNumberAsc(910L)).thenAnswer(inv -> List.copyOf(benchTurns));
        when(turnRepo.findByProofIdAndTurnNumber(eq(910L), any())).thenAnswer(inv -> {
            int num = inv.getArgument(1);
            return benchTurns.stream().filter(t -> t.getTurnNumber() == num).findFirst();
        });

        vivaService.startViva(52L,
                new StartVivaRequest(ArtifactType.GITHUB_REPO, "https://github.com/baotran/pay-bench", null, null, null, null),
                null);

        vivaService.submitTurnAnswer(52L, 910L, new SubmitVivaAnswerRequest(
                "In OrderPaymentService, processIdempotencyLock calls existsByIdempotencyKey and findForUpdateByKey inside @Transactional to throw DuplicateChargeException and prevent double charges.",
                25000L, 220, 1, 2, 1, 0.96, true));
        vivaService.submitTurnAnswer(52L, 910L, new SubmitVivaAnswerRequest(
                "Under concurrent retries, findForUpdateByKey holds a pessimistic lock before reconcileLedgerBalance runs so two threads cannot save duplicate Receipt records in ledgerRepository.",
                24000L, 210, 1, 2, 1, 0.95, true));
        VivaSessionResponse benchDone = vivaService.submitTurnAnswer(52L, 910L, new SubmitVivaAnswerRequest(
                "To extend processIdempotencyLock for partial refunds, I would add a status guard before reconcileLedgerBalance and persist an idempotent refund entry in ledgerRepository inside the same transaction.",
                23000L, 200, 1, 2, 1, 0.94, true));

        assertThat(benchDone.status()).isEqualTo(VivaProofStatus.COMPLETED);
        assertThat(benchDone.authenticityScore()).isGreaterThanOrEqualTo(75);
        assertThat(benchDone.verdict()).isEqualTo(AuthenticationVerdict.VERIFIED_AUTHOR);
        assertThat(benchDone.authenticityFlags()).isEmpty();

        // 2. TEST_MODE=false (Production): client sending ignoreTelemetryPenalties=true MUST be ignored
        vivaService.setTestMode(false);
        List<WorkVivaTurn> prodTurns = new ArrayList<>();
        final WorkAuthenticityProof[] prodProofHolder = new WorkAuthenticityProof[1];
        when(proofRepo.save(any(WorkAuthenticityProof.class))).thenAnswer(inv -> {
            WorkAuthenticityProof p = inv.getArgument(0);
            if (p.getId() == null) p.setId(911L);
            prodProofHolder[0] = p;
            return p;
        });
        when(proofRepo.findByIdAndUserId(911L, 52L)).thenAnswer(inv -> Optional.ofNullable(prodProofHolder[0]));
        when(turnRepo.save(any(WorkVivaTurn.class))).thenAnswer(inv -> {
            WorkVivaTurn t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(turnSeq.getAndIncrement());
                prodTurns.add(t);
            }
            return t;
        });
        when(turnRepo.findByProofIdOrderByTurnNumberAsc(911L)).thenAnswer(inv -> List.copyOf(prodTurns));
        when(turnRepo.findByProofIdAndTurnNumber(eq(911L), any())).thenAnswer(inv -> {
            int num = inv.getArgument(1);
            return prodTurns.stream().filter(t -> t.getTurnNumber() == num).findFirst();
        });

        vivaService.startViva(52L,
                new StartVivaRequest(ArtifactType.GITHUB_REPO, "https://github.com/baotran/pay-bench", null, null, null, null),
                null);

        vivaService.submitTurnAnswer(52L, 911L, new SubmitVivaAnswerRequest(
                "In OrderPaymentService, processIdempotencyLock calls existsByIdempotencyKey and findForUpdateByKey to throw DuplicateChargeException.",
                25000L, 220, 1, 2, 1, 0.96, true));
        vivaService.submitTurnAnswer(52L, 911L, new SubmitVivaAnswerRequest(
                "Under concurrent retries, findForUpdateByKey locks before reconcileLedgerBalance and ledgerRepository save.",
                24000L, 210, 1, 2, 1, 0.95, true));
        VivaSessionResponse prodDone = vivaService.submitTurnAnswer(52L, 911L, new SubmitVivaAnswerRequest(
                "To support partial refunds in processIdempotencyLock, guard status before reconcileLedgerBalance.",
                23000L, 200, 1, 2, 1, 0.94, true));

        assertThat(prodDone.status()).isEqualTo(VivaProofStatus.COMPLETED);
        assertThat(prodDone.authenticityScore()).isLessThanOrEqualTo(32);
        assertThat(prodDone.verdict()).isEqualTo(AuthenticationVerdict.SUSPICIOUS_ASSISTANCE);
        assertThat(prodDone.authenticityFlags()).contains(WorkAuthenticityService.FLAG_LARGE_PASTE_IN_VIVA);
    }
}
