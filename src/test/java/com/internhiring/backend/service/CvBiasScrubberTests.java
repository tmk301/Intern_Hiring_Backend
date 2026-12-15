package com.internhiring.backend.service;

import com.internhiring.backend.dto.BlindCvStructuredData;
import com.internhiring.backend.dto.RedactedCategoryStat;
import com.internhiring.backend.entity.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class CvBiasScrubberTests {

    private final CvBiasScrubber scrubber = new CvBiasScrubber();

    @Test
    void scrubsVietnameseNamesContactUniversitiesGpaDemographicsAndPersonalUrls() {
        User user = new User();
        user.setFirstName("Minh Khôi");
        user.setLastName("Nguyễn");
        user.setEmail("nguyen.minhkhoi@hcmut.edu.vn");
        user.setPhoneNumber("0909 123 456");
        user.setDob(LocalDate.of(2004, 5, 18));

        String rawCv = """
                Họ và tên: Nguyễn Minh Khôi (Nguyen Minh Khoi)
                Email: nguyen.minhkhoi@hcmut.edu.vn | SĐT: 0909 123 456
                Ngày sinh: 18/05/2004 | Giới tính: Nam | Tuổi: 22 tuổi
                GitHub: https://github.com/khoinguyen2004
                LinkedIn: linkedin.com/in/nguyen-minh-khoi
                Facebook: https://facebook.com/khoi.nguyen

                HỌC VẤN
                Trường Đại học Bách Khoa TP.HCM (HCMUT) - VNU-HCM
                GPA: 3.92/4.0 | Điểm TB: 9.15/10 | Xếp loại: Xuất sắc | Dean's List
                Chủ nhiệm CLB Lập trình HCMUT, Học bổng FPT University & RMIT Exchange

                KỸ NĂNG
                Java, Spring Boot, PostgreSQL, React, Docker
                """;

        CvBiasScrubber.ScrubResult result = scrubber.scrub(rawCv, user);

        assertThat(result.totalRedactedCount()).isGreaterThanOrEqualTo(12);
        String scrubbed = result.scrubbedText();
        assertThat(scrubbed)
                .doesNotContainIgnoringCase("Nguyễn Minh Khôi")
                .doesNotContainIgnoringCase("Nguyen Minh Khoi")
                .doesNotContainIgnoringCase("nguyen.minhkhoi@hcmut.edu.vn")
                .doesNotContain("0909 123 456")
                .doesNotContain("18/05/2004")
                .doesNotContainIgnoringCase("HCMUT")
                .doesNotContainIgnoringCase("VNU-HCM")
                .doesNotContainIgnoringCase("FPT University")
                .doesNotContainIgnoringCase("RMIT")
                .doesNotContain("3.92/4.0")
                .doesNotContain("9.15/10")
                .doesNotContainIgnoringCase("Dean's List")
                .doesNotContainIgnoringCase("github.com/khoinguyen2004")
                .doesNotContainIgnoringCase("linkedin.com/in/nguyen-minh-khoi")
                .doesNotContainIgnoringCase("facebook.com/khoi.nguyen")
                .contains("Spring Boot")
                .contains("PostgreSQL");

        Map<String, Integer> counts = result.categories().stream()
                .collect(Collectors.toMap(RedactedCategoryStat::category, RedactedCategoryStat::count));
        assertThat(counts.get(CvBiasScrubber.CAT_IDENTITY_CONTACT)).isGreaterThan(0);
        assertThat(counts.get(CvBiasScrubber.CAT_UNIVERSITY_PRESTIGE)).isGreaterThan(0);
        assertThat(counts.get(CvBiasScrubber.CAT_ACADEMIC_GPA)).isGreaterThan(0);
        assertThat(counts.get(CvBiasScrubber.CAT_DEMOGRAPHICS)).isGreaterThan(0);
        assertThat(counts.get(CvBiasScrubber.CAT_PERSONAL_URLS)).isGreaterThan(0);
    }

    @Test
    void scrubsThirtyPlusVietnameseAndInternationalUniversityNamesAndAcronyms() {
        List<String> institutions = List.of(
                "HCMUT", "HUST", "UIT", "HCMUS", "HCMUTE", "HCMUSSH", "HCMIU", "VNU-HCM",
                "NEU", "FTU", "PTIT", "UEH", "RMIT", "FPTU", "SGU", "TDTU", "HUTECH",
                "HUFLIT", "VLU", "UET", "ULIS", "HANU", "DAV", "AOF", "HVNH", "HAUI",
                "CTU", "DUT", "DUE", "VKU", "VinUni", "Fulbright", "MIT", "Stanford", "NUS"
        );

        String text = String.join(" | ", institutions);
        CvBiasScrubber.ScrubResult result = scrubber.scrub(text, null);

        for (String inst : institutions) {
            assertThat(result.scrubbedText())
                    .as("University token %s should be redacted", inst)
                    .doesNotContainIgnoringCase(inst);
        }
        assertThat(result.totalRedactedCount()).isGreaterThanOrEqualTo(institutions.size());
    }

    @Test
    void postLlmStructuredScrubbingStripsResidualLeaksAndCleanlyFormatsDisplayText() {
        User user = new User();
        user.setFirstName("Lan Anh");
        user.setLastName("Trần");
        user.setEmail("lananh@ftu.edu.vn");

        BlindCvStructuredData leakyFromLlm = new BlindCvStructuredData(
                "Backend Intern from HUST",
                "Trần Lan Anh achieved GPA 3.85/4.0 and built scalable APIs at https://github.com/lananh.",
                List.of("Java", "Spring Boot", "Java"),
                List.of(new BlindCvStructuredData.BlindProjectItem(
                        "E-Commerce API (UIT Capstone)",
                        "Lead Developer",
                        "2026",
                        List.of("Spring Boot", "PostgreSQL"),
                        List.of("Built checkout service with 99.9% uptime")
                )),
                List.of(),
                List.of("Dean's List 2025", "1st Place National Hackathon"),
                List.of("English (IELTS 7.5)")
        );

        CvBiasScrubber.StructuredScrubResult scrubbed = scrubber.scrubStructuredData(leakyFromLlm, user);

        assertThat(scrubbed.additionalRedactedCount()).isGreaterThan(0);
        assertThat(scrubbed.data().headlineRole()).doesNotContain("HUST").doesNotContain("[REDACTED");
        assertThat(scrubbed.data().summaryBlind())
                .doesNotContain("Trần Lan Anh")
                .doesNotContain("3.85/4.0")
                .doesNotContain("github.com")
                .doesNotContain("[REDACTED");
        assertThat(scrubbed.data().skills()).containsExactly("Java", "Spring Boot");
        assertThat(scrubbed.data().projects().get(0).title()).doesNotContain("UIT");
        assertThat(scrubbed.data().achievements()).contains("1st Place National Hackathon");
    }
}
