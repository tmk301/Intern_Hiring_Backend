package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.config.SupabaseConfig;
import com.internhiring.backend.dto.BlindCvResponse;
import com.internhiring.backend.entity.BlindCvExtractionSource;
import com.internhiring.backend.entity.CandidateBlindCv;
import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.CandidateBlindCvRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.util.Translator;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class PdfTextExtractorAndBlindCvServiceTests {

    private static final String SUPABASE_REF = "hpcftizswcxosgcjoegt";
    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com";
    private static final String GEMINI_MODEL = "gemini-2.5-flash";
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
    void extractsRealPdfBytesRejectsEncryptedAndBlocksSsrfUrls() throws Exception {
        byte[] validPdf = createPdfBytes(List.of(
                "Backend Engineering Intern",
                "SKILLS: Java, Spring Boot, PostgreSQL, Docker",
                "PROJECTS: Built REST API with Flyway migrations"
        ), false);

        RestClient.Builder storageBuilder = RestClient.builder();
        MockRestServiceServer storageServer = MockRestServiceServer.bindTo(storageBuilder).build();
        PdfTextExtractorService extractor = new PdfTextExtractorService(storageBuilder.build(), SUPABASE_REF);

        String extracted = extractor.extractTextFromBytes(validPdf);
        assertThat(extracted).contains("Spring Boot").contains("PostgreSQL");

        // Encrypted PDF must be rejected
        byte[] encryptedPdf = createPdfBytes(List.of("Secret CV content for test user"), true);
        assertThatThrownBy(() -> extractor.extractTextFromBytes(encryptedPdf))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("password-protected");

        // Anti-SSRF: block non-Supabase host, http scheme, and path traversal with ZERO HTTP calls
        User user = candidateWithCv("cv-evil", "https://evil.example.com/storage/v1/object/public/cv/a.pdf");
        assertThatThrownBy(() -> extractor.extractFromUserCv(user, "cv-evil"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trusted storage host");

        User httpUser = candidateWithCv("cv-http", "http://" + SUPABASE_REF + ".supabase.co/storage/v1/object/public/cv/a.pdf");
        assertThatThrownBy(() -> extractor.extractFromUserCv(httpUser, "cv-http"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trusted storage host");

        User traversalUser = candidateWithCv("cv-trav", "https://" + SUPABASE_REF + ".supabase.co/storage/v1/object/public/cv/../../secrets");
        assertThatThrownBy(() -> extractor.extractFromUserCv(traversalUser, "cv-trav"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trusted storage host");

        storageServer.verify(); // 0 requests sent for blocked SSRF URLs

        // Trusted Supabase CV URL downloads and extracts cleanly
        String trustedUrl = "https://" + SUPABASE_REF + ".supabase.co/storage/v1/object/public/cv/user-1/resume.pdf";
        storageServer.expect(requestTo(trustedUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(validPdf, MediaType.APPLICATION_PDF));

        User trustedUser = candidateWithCv("cv-ok", trustedUrl);
        PdfTextExtractorService.ExtractedCvSource result = extractor.extractFromUserCv(trustedUser, "cv-ok");
        storageServer.verify();
        assertThat(result.extractedText()).contains("Backend Engineering Intern");
    }

    @Test
    void blindCvServiceUsesGeminiJsonAndFallsBackDeterministicallyWhileRotatingActiveCv() throws Exception {
        byte[] cvPdf = createPdfBytes(List.of(
                "Nguyen Van A - Backend Intern",
                "Email: nguyenvana@hcmut.edu.vn Phone: 0912345678",
                "EDUCATION",
                "HCMUT - GPA 3.90/4.0 - Dean's List",
                "SKILLS",
                "Java, Spring Boot, PostgreSQL, Docker, Git",
                "PROJECTS",
                "Task Queue Engine",
                "Designed async job processor handling 500 req/s"
        ), false);

        CandidateBlindCvRepository blindCvRepo = mock(CandidateBlindCvRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        PdfTextExtractorService extractor = new PdfTextExtractorService(RestClient.builder().build(), SUPABASE_REF);
        CvBiasScrubber scrubber = new CvBiasScrubber();

        User candidate = new User();
        candidate.setId(77L);
        candidate.setFirstName("Van A");
        candidate.setLastName("Nguyen");
        candidate.setEmail("nguyenvana@hcmut.edu.vn");
        candidate.setRole(Role.CANDIDATE);

        CandidateBlindCv oldActive = new CandidateBlindCv();
        oldActive.setId(1L);
        oldActive.setActive(true);

        when(userRepo.findById(77L)).thenReturn(Optional.of(candidate));
        when(blindCvRepo.findByUserIdAndActiveTrue(77L)).thenReturn(List.of(oldActive));
        when(blindCvRepo.save(any(CandidateBlindCv.class))).thenAnswer(inv -> {
            CandidateBlindCv entity = inv.getArgument(0);
            entity.setId(2L);
            return entity;
        });

        // 1. Gemini happy path with MockRestServiceServer
        RestClient.Builder geminiBuilder = RestClient.builder().baseUrl(GEMINI_BASE);
        MockRestServiceServer geminiServer = MockRestServiceServer.bindTo(geminiBuilder).build();
        String llmInner = """
                {
                  "headlineRole": "Java Backend Intern",
                  "summaryBlind": "Hands-on backend developer experienced with Spring Boot and PostgreSQL.",
                  "skills": ["Java", "Spring Boot", "PostgreSQL", "Docker"],
                  "projects": [{"title": "Task Queue Engine", "role": "Author", "duration": "2026", "techStack": ["Java", "PostgreSQL"], "highlights": ["Processed 500 req/s"]}],
                  "experience": [],
                  "achievements": [],
                  "spokenLanguages": ["English"]
                }
                """;
        String geminiEnvelope = OBJECT_MAPPER.writeValueAsString(Map.of(
                "candidates", List.of(Map.of("content", Map.of("parts", List.of(Map.of("text", llmInner)))))
        ));
        geminiServer.expect(requestTo(GEMINI_BASE + "/v1beta/models/" + GEMINI_MODEL + ":generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andRespond(withSuccess(geminiEnvelope, MediaType.APPLICATION_JSON));

        BlindCvService geminiService = new BlindCvService(
                blindCvRepo, userRepo, extractor, scrubber, OBJECT_MAPPER,
                geminiBuilder.build(), true, "test-key", GEMINI_MODEL);

        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", MediaType.APPLICATION_PDF_VALUE, cvPdf);
        BlindCvResponse resp = geminiService.generateFromUploadedPdf(77L, file);

        geminiServer.verify();
        assertThat(oldActive.isActive()).isFalse();
        assertThat(resp.extractionSource()).isEqualTo(BlindCvExtractionSource.LLM_GEMINI);
        assertThat(resp.headlineRole()).isEqualTo("Java Backend Intern");
        assertThat(resp.redactedCount()).isGreaterThanOrEqualTo(4);
        assertThat(resp.toRecruiterBlindView().redactedItems()).isEmpty();
        assertThat(resp.toRecruiterBlindView().sourceFileName()).isNull();
        verify(blindCvRepo).saveAll(List.of(oldActive));

        // 2. Deterministic offline fallback when Gemini disabled
        BlindCvService offlineService = new BlindCvService(
                blindCvRepo, userRepo, extractor, scrubber, OBJECT_MAPPER,
                null, false, "", GEMINI_MODEL);
        BlindCvResponse fallbackResp = offlineService.generateFromUploadedPdf(77L, file);

        assertThat(fallbackResp.extractionSource()).isEqualTo(BlindCvExtractionSource.DETERMINISTIC_PARSER);
        assertThat(fallbackResp.skills()).contains("Java", "Spring Boot", "PostgreSQL");
        assertThat(fallbackResp.summaryBlind()).doesNotContain("HCMUT").doesNotContain("3.90");
    }

    @Test
    void generateFromUploadedPdfAutoSavesToSupabaseStorageAndUserCvListAndEnforcesQuota() throws Exception {
        byte[] cvPdf = createPdfBytes(List.of(
                "Software Engineering Intern",
                "Skills: Java, Spring Boot, React, PostgreSQL",
                "Built an e-commerce backend with 99.9% uptime and REST APIs."
        ), false);

        String projectRef = "hpcftizswcxosgcjoegt";
        CandidateBlindCvRepository blindCvRepo = mock(CandidateBlindCvRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        PdfTextExtractorService extractor = new PdfTextExtractorService(RestClient.create(), projectRef);
        CvBiasScrubber scrubber = new CvBiasScrubber();

        UUID supaId = UUID.randomUUID();
        User candidate = new User();
        candidate.setId(88L);
        candidate.setSupabaseId(supaId);
        candidate.setFirstName("Khue");
        candidate.setLastName("Truong");
        candidate.setEmail("khue@example.com");
        candidate.setRole(Role.CANDIDATE);
        candidate.setCvList(List.of());

        when(userRepo.findById(88L)).thenReturn(Optional.of(candidate));
        when(userRepo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(blindCvRepo.findByUserIdAndActiveTrue(88L)).thenReturn(List.of());
        when(blindCvRepo.save(any(CandidateBlindCv.class))).thenAnswer(inv -> {
            CandidateBlindCv c = inv.getArgument(0);
            c.setId(501L);
            return c;
        });

        SupabaseConfig supaConfig = new SupabaseConfig();
        supaConfig.setProjectRef(projectRef);
        supaConfig.setAnonKey("anon-key");
        supaConfig.setServiceRoleKey("srv-key");

        RestClient.Builder storageBuilder = RestClient.builder();
        MockRestServiceServer storageServer = MockRestServiceServer.bindTo(storageBuilder).build();
        storageServer.expect(requestTo(startsWith("https://" + projectRef + ".supabase.co/storage/v1/object/cv/" + supaId + "/resume_")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer srv-key"))
                .andExpect(header("apikey", "anon-key"))
                .andRespond(withSuccess("{\"Key\":\"cv/ok\"}", MediaType.APPLICATION_JSON));

        BlindCvService service = new BlindCvService(
                blindCvRepo, userRepo, extractor, scrubber, OBJECT_MAPPER,
                null, false, "", GEMINI_MODEL);
        service.setSupabaseConfig(supaConfig);
        service.setStorageRestClient(storageBuilder.build());

        MockMultipartFile file = new MockMultipartFile("file", "my_cv.pdf", MediaType.APPLICATION_PDF_VALUE, cvPdf);
        BlindCvResponse resp = service.generateFromUploadedPdf(88L, file);

        storageServer.verify();
        verify(userRepo).save(candidate);
        assertThat(candidate.getCvList()).hasSize(1);
        CvItem savedCv = candidate.getCvList().get(0);
        assertThat(savedCv.getName()).isEqualTo("my_cv.pdf");
        assertThat(savedCv.getIsDefault()).isTrue();
        assertThat(savedCv.getUrl()).startsWith("https://" + projectRef + ".supabase.co/storage/v1/object/public/cv/" + supaId + "/resume_");
        assertThat(resp.sourceCvId()).isEqualTo(savedCv.getId());

        // Quota enforcement: non-member with 3 saved CVs cannot upload a 4th via Blind Passport
        candidate.setCvList(List.of(
                new CvItem("1", "a.pdf", "https://x/1.pdf", 1L, true),
                new CvItem("2", "b.pdf", "https://x/2.pdf", 2L, false),
                new CvItem("3", "c.pdf", "https://x/3.pdf", 3L, false)
        ));
        assertThatThrownBy(() -> service.generateFromUploadedPdf(88L, file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("3");
    }

    private static User candidateWithCv(String cvId, String url) {
        User u = new User();
        u.setId(1L);
        u.setCvList(List.of(new CvItem(cvId, "resume.pdf", url, System.currentTimeMillis(), true)));
        return u;
    }

    private static byte[] createPdfBytes(List<String> lines, boolean encrypt) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(16f);
                cs.newLineAtOffset(50, 720);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            if (encrypt) {
                AccessPermission ap = new AccessPermission();
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner123", "user123", ap);
                policy.setEncryptionKeyLength(128);
                doc.protect(policy);
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
