package com.internhiring.backend.service;

import com.internhiring.backend.dto.BlindCvStructuredData;
import com.internhiring.backend.dto.RedactedCategoryStat;
import com.internhiring.backend.entity.User;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class CvBiasScrubber {

    public static final String CAT_IDENTITY_CONTACT = "IDENTITY_CONTACT";
    public static final String CAT_UNIVERSITY_PRESTIGE = "UNIVERSITY_PRESTIGE";
    public static final String CAT_ACADEMIC_GPA = "ACADEMIC_GPA";
    public static final String CAT_DEMOGRAPHICS = "DEMOGRAPHICS";
    public static final String CAT_PERSONAL_URLS = "PERSONAL_URLS";

    private static final String TOKEN_CONTACT = "[REDACTED_CONTACT]";
    private static final String TOKEN_EMAIL = "[REDACTED_EMAIL]";
    private static final String TOKEN_PHONE = "[REDACTED_PHONE]";
    private static final String TOKEN_INSTITUTION = "[REDACTED_INSTITUTION]";
    private static final String TOKEN_GPA = "[REDACTED_GPA]";
    private static final String TOKEN_DEMOGRAPHIC = "[REDACTED_DEMOGRAPHIC]";
    private static final String TOKEN_URL = "[REDACTED_URL]";

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(?<!\\d)(?:\\+?84|0)(?:[\\s.-]*\\d){8,10}(?!\\d)");

    private static final Pattern LABELED_NAME_OR_ADDRESS_PATTERN =
            Pattern.compile("(?im)^\\s*(?:Họ\\s*(?:và\\s*)?tên|Ho\\s*(?:va\\s*)?ten|Full\\s*Name|Địa\\s*chỉ|Dia\\s*chi|Address)\\s*[:\\-]\\s*([^\\n]+)$");

    private static final Pattern PERSONAL_URL_PATTERN = Pattern.compile(
            "(?iu)(?:https?://)?(?:www\\.)?(?:github\\.com|gitlab\\.com|bitbucket\\.org|linkedin\\.com|facebook\\.com|fb\\.com|behance\\.net|dribbble\\.com|medium\\.com|dev\\.to|leetcode\\.com|codeforces\\.com|kaggle\\.com|huggingface\\.co|twitter\\.com|x\\.com|instagram\\.com|tiktok\\.com)/[^\\s,;)<>\\]]+"
    );

    private static final Pattern GENERIC_HTTP_URL_PATTERN =
            Pattern.compile("(?iu)https?://[^\\s,;)<>\\]]+");

    private static final Pattern UNIVERSITY_PHRASE_PATTERN = Pattern.compile(
            "(?iu)(?:\\b(?:Trường\\s+)?(?:Đại\\s+học|Cao\\s+đẳng|Học\\s+viện|ĐH|CĐ|HV|Dai\\s+hoc|Cao\\s+dang|Hoc\\s+vien)\\s+[\\p{L}0-9&\\-\\. ]{2,65}(?=[\\n,;•|()]|$))"
            + "|(?:\\bUniversity\\s+of\\s+[A-Za-z][A-Za-z\\s&\\-']{2,55})"
            + "|(?:\\b[A-Z][A-Za-z\\s&\\-']{1,45}\\s+(?:University|Institute\\s+of\\s+Technology|Polytechnic|College)\\b)"
    );

    private static final Pattern UNIVERSITY_ACRONYM_PATTERN = Pattern.compile(
            "(?u)(?<![\\p{L}\\d])("
            + "HCMUT|HUST|HCMUS|HCMUTE|HCMUSSH|HCMIU|VNU-HCM|VNU-HN|VNUHCM|VNU|ĐHQG|DHQG|"
            + "UIT|NEU|FTU|PTIT|UEH|RMIT|FPTU|FPT\\s+University|SGU|TDTU|HUTECH|HUFLIT|VLU|"
            + "UET|ULIS|HANU|DAV|AOF|HVNH|TMU|UTC|HAUI|HUMG|NLU|CTU|DUT|DUE|UFLS|VKU|"
            + "VinUni|Fulbright|Swinburne|Greenwich|BUV|Phenikaa|USTH|Bách\\s+Khoa|Bach\\s+Khoa|"
            + "Kinh\\s+tế\\s+Quốc\\s+dân|Ngoại\\s+thương|Khoa\\s+học\\s+Tự\\s+nhiên|"
            + "Công\\s+nghệ\\s+Thông\\s+tin|Bưu\\s+chính\\s+Viễn\\s+thông|"
            + "MIT|Stanford|Harvard|Oxford|Cambridge|NUS|NTU"
            + ")(?![\\p{L}\\d])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern GPA_PATTERN = Pattern.compile(
            "(?iu)(?:\\b(?:C?GPA|Điểm\\s*(?:TB|trung\\s*bình(?:\\s*tích\\s*lũy)?)|Diem\\s*(?:TB|trung\\s*binh)|Grade\\s*Point\\s*Average)\\s*[:=]?\\s*\\d(?:[.,]\\d{1,2})?(?:\\s*/\\s*(?:4(?:\\.0+)?|10(?:\\.0+)?))?)"
            + "|(?:\\b[1-4][.,]\\d{1,2}\\s*/\\s*4(?:\\.0{1,2})?\\b)"
            + "|(?:\\b(?:[5-9][.,]\\d{1,2}|10(?:[.,]0{1,2})?)\\s*/\\s*10(?:\\.0{1,2})?\\b)"
            + "|(?:\\b(?:Xếp\\s*loại|Xep\\s*loai|Học\\s*lực|Hoc\\s*luc|Tốt\\s*nghiệp\\s*loại|Classification|Honors?)\\s*[:=]?\\s*(?:Xuất\\s*sắc|Xuat\\s*sac|Giỏi|Gioi|Khá|Kha|Trung\\s*bình|Distinction|High\\s*Distinction|First[- ]Class|Summa\\s+Cum\\s+Laude|Magna\\s+Cum\\s+Laude|Cum\\s+Laude)\\b)"
            + "|(?:\\bDean'?s\\s+List\\b)"
    );

    private static final Pattern DEMOGRAPHIC_PATTERN = Pattern.compile(
            "(?iu)(?:\\b(?:Giới\\s*tính|Gioi\\s*tinh|Gender|Sex)\\s*[:=]\\s*(?:Nam|Nữ|Nu|Khác|Khac|Male|Female|Non-binary|Other)\\b)"
            + "|(?:\\b(?:Ngày\\s*sinh|Ngay\\s*sinh|Năm\\s*sinh|Nam\\s*sinh|Date\\s*of\\s*Birth|DOB|Birth\\s*Date)\\s*[:=]?\\s*(?:\\d{1,2}[/\\-.]\\d{1,2}[/\\-.]\\d{2,4}|\\d{4}))"
            + "|(?:\\b(?:Tuổi|Tuoi|Age)\\s*[:=]?\\s*\\d{2}(?:\\s*(?:tuổi|tuoi|years?\\s*old))?\\b)"
    );

    private static final Pattern REDACTED_TOKEN_CLEANUP =
            Pattern.compile("\\[REDACTED_(?:CONTACT|EMAIL|PHONE|INSTITUTION|GPA|DEMOGRAPHIC|URL)]");

    public record ScrubResult(
            String scrubbedText,
            List<RedactedCategoryStat> categories,
            int totalRedactedCount
    ) {
    }

    public ScrubResult scrub(String input, User user) {
        return scrub(input, user, List.of());
    }

    public ScrubResult scrub(String input, User user, List<String> extraSensitiveTokens) {
        if (input == null || input.isBlank()) {
            return new ScrubResult("", emptyStats(), 0);
        }

        Map<String, CategoryAccumulator> accumulators = new LinkedHashMap<>();
        accumulators.put(CAT_IDENTITY_CONTACT, new CategoryAccumulator());
        accumulators.put(CAT_UNIVERSITY_PRESTIGE, new CategoryAccumulator());
        accumulators.put(CAT_ACADEMIC_GPA, new CategoryAccumulator());
        accumulators.put(CAT_DEMOGRAPHICS, new CategoryAccumulator());
        accumulators.put(CAT_PERSONAL_URLS, new CategoryAccumulator());

        String text = input;

        // 1. Personal URLs first so email/handle patterns inside URLs are categorized cleanly
        text = replacePattern(text, PERSONAL_URL_PATTERN, TOKEN_URL, accumulators.get(CAT_PERSONAL_URLS));
        text = replacePattern(text, GENERIC_HTTP_URL_PATTERN, TOKEN_URL, accumulators.get(CAT_PERSONAL_URLS));

        // 2. Identity & Contact
        if (user != null) {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                text = replaceLiteralIgnoreCase(text, user.getEmail().trim(), TOKEN_EMAIL, accumulators.get(CAT_IDENTITY_CONTACT));
            }
            if (user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank()) {
                text = replaceLiteralIgnoreCase(text, user.getPhoneNumber().trim(), TOKEN_PHONE, accumulators.get(CAT_IDENTITY_CONTACT));
            }
            for (String nameVariant : buildUserNameVariants(user)) {
                text = replaceWordBoundedIgnoreCase(text, nameVariant, TOKEN_CONTACT, accumulators.get(CAT_IDENTITY_CONTACT));
            }
            if (user.getDob() != null) {
                for (String dobVariant : buildDobVariants(user.getDob())) {
                    text = replaceLiteralIgnoreCase(text, dobVariant, TOKEN_DEMOGRAPHIC, accumulators.get(CAT_DEMOGRAPHICS));
                }
            }
        }

        if (extraSensitiveTokens != null) {
            for (String extra : extraSensitiveTokens) {
                if (extra != null && extra.trim().length() >= 2) {
                    text = replaceWordBoundedIgnoreCase(text, extra.trim(), TOKEN_CONTACT, accumulators.get(CAT_IDENTITY_CONTACT));
                }
            }
        }

        text = replacePattern(text, EMAIL_PATTERN, TOKEN_EMAIL, accumulators.get(CAT_IDENTITY_CONTACT));
        text = replacePattern(text, PHONE_PATTERN, TOKEN_PHONE, accumulators.get(CAT_IDENTITY_CONTACT));
        text = replacePattern(text, LABELED_NAME_OR_ADDRESS_PATTERN, TOKEN_CONTACT, accumulators.get(CAT_IDENTITY_CONTACT));

        // 3. University & School Prestige (phrases before standalone acronyms)
        text = replacePattern(text, UNIVERSITY_PHRASE_PATTERN, TOKEN_INSTITUTION, accumulators.get(CAT_UNIVERSITY_PRESTIGE));
        text = replacePattern(text, UNIVERSITY_ACRONYM_PATTERN, TOKEN_INSTITUTION, accumulators.get(CAT_UNIVERSITY_PRESTIGE));

        // 4. GPA & Academic Honors
        text = replacePattern(text, GPA_PATTERN, TOKEN_GPA, accumulators.get(CAT_ACADEMIC_GPA));

        // 5. Demographics (Gender, DOB, Age)
        text = replacePattern(text, DEMOGRAPHIC_PATTERN, TOKEN_DEMOGRAPHIC, accumulators.get(CAT_DEMOGRAPHICS));

        List<RedactedCategoryStat> stats = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, CategoryAccumulator> entry : accumulators.entrySet()) {
            CategoryAccumulator acc = entry.getValue();
            total += acc.count;
            stats.add(new RedactedCategoryStat(entry.getKey(), acc.count, List.copyOf(acc.maskedExamples)));
        }

        return new ScrubResult(text, List.copyOf(stats), total);
    }

    public record StructuredScrubResult(
            BlindCvStructuredData data,
            List<RedactedCategoryStat> additionalCategories,
            int additionalRedactedCount
    ) {
    }

    public StructuredScrubResult scrubStructuredData(BlindCvStructuredData data, User user) {
        if (data == null) {
            return new StructuredScrubResult(
                    new BlindCvStructuredData("", "", List.of(), List.of(), List.of(), List.of(), List.of()),
                    emptyStats(),
                    0
            );
        }

        Map<String, CategoryAccumulator> merged = new LinkedHashMap<>();
        merged.put(CAT_IDENTITY_CONTACT, new CategoryAccumulator());
        merged.put(CAT_UNIVERSITY_PRESTIGE, new CategoryAccumulator());
        merged.put(CAT_ACADEMIC_GPA, new CategoryAccumulator());
        merged.put(CAT_DEMOGRAPHICS, new CategoryAccumulator());
        merged.put(CAT_PERSONAL_URLS, new CategoryAccumulator());

        String headline = cleanDisplay(scrubAndAccumulate(data.headlineRole(), user, merged));
        String summary = cleanDisplay(scrubAndAccumulate(data.summaryBlind(), user, merged));
        List<String> skills = scrubStringList(data.skills(), user, merged);
        List<String> achievements = scrubStringList(data.achievements(), user, merged);
        List<String> languages = scrubStringList(data.spokenLanguages(), user, merged);

        List<BlindCvStructuredData.BlindProjectItem> projects = new ArrayList<>();
        if (data.projects() != null) {
            for (BlindCvStructuredData.BlindProjectItem item : data.projects()) {
                if (item == null) continue;
                String title = cleanDisplay(scrubAndAccumulate(item.title(), user, merged));
                String role = cleanDisplay(scrubAndAccumulate(item.role(), user, merged));
                String duration = cleanDisplay(scrubAndAccumulate(item.duration(), user, merged));
                List<String> stack = scrubStringList(item.techStack(), user, merged);
                List<String> highlights = scrubStringList(item.highlights(), user, merged);
                if (!title.isBlank() || !highlights.isEmpty()) {
                    projects.add(new BlindCvStructuredData.BlindProjectItem(
                            title.isBlank() ? "Project" : title,
                            role,
                            duration,
                            stack,
                            highlights
                    ));
                }
            }
        }

        List<BlindCvStructuredData.BlindExperienceItem> experiences = new ArrayList<>();
        if (data.experience() != null) {
            for (BlindCvStructuredData.BlindExperienceItem item : data.experience()) {
                if (item == null) continue;
                String role = cleanDisplay(scrubAndAccumulate(item.role(), user, merged));
                String org = cleanDisplay(scrubAndAccumulate(item.organizationDescriptor(), user, merged));
                String duration = cleanDisplay(scrubAndAccumulate(item.duration(), user, merged));
                List<String> highlights = scrubStringList(item.highlights(), user, merged);
                if (!role.isBlank() || !highlights.isEmpty()) {
                    experiences.add(new BlindCvStructuredData.BlindExperienceItem(
                            role.isBlank() ? "Contributor" : role,
                            org,
                            duration,
                            highlights
                    ));
                }
            }
        }

        List<RedactedCategoryStat> stats = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, CategoryAccumulator> entry : merged.entrySet()) {
            total += entry.getValue().count;
            stats.add(new RedactedCategoryStat(entry.getKey(), entry.getValue().count, List.copyOf(entry.getValue().maskedExamples)));
        }

        return new StructuredScrubResult(
                new BlindCvStructuredData(headline, summary, skills, List.copyOf(projects), List.copyOf(experiences), achievements, languages),
                List.copyOf(stats),
                total
        );
    }

    public List<RedactedCategoryStat> mergeStats(List<RedactedCategoryStat> first, List<RedactedCategoryStat> second) {
        Map<String, CategoryAccumulator> map = new LinkedHashMap<>();
        map.put(CAT_IDENTITY_CONTACT, new CategoryAccumulator());
        map.put(CAT_UNIVERSITY_PRESTIGE, new CategoryAccumulator());
        map.put(CAT_ACADEMIC_GPA, new CategoryAccumulator());
        map.put(CAT_DEMOGRAPHICS, new CategoryAccumulator());
        map.put(CAT_PERSONAL_URLS, new CategoryAccumulator());

        accumulateStats(map, first);
        accumulateStats(map, second);

        List<RedactedCategoryStat> merged = new ArrayList<>();
        for (Map.Entry<String, CategoryAccumulator> entry : map.entrySet()) {
            merged.add(new RedactedCategoryStat(entry.getKey(), entry.getValue().count, List.copyOf(entry.getValue().maskedExamples)));
        }
        return List.copyOf(merged);
    }

    public static String stripVietnameseDiacritics(String input) {
        if (input == null) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD);
        return normalized
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D');
    }

    private List<String> scrubStringList(List<String> rawList, User user, Map<String, CategoryAccumulator> merged) {
        if (rawList == null || rawList.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : rawList) {
            String cleaned = cleanDisplay(scrubAndAccumulate(item, user, merged));
            if (!cleaned.isBlank() && seen.add(cleaned.toLowerCase(Locale.ROOT))) {
                result.add(cleaned);
            }
        }
        return List.copyOf(result);
    }

    private String scrubAndAccumulate(String text, User user, Map<String, CategoryAccumulator> merged) {
        if (text == null || text.isBlank()) {
            return "";
        }
        ScrubResult res = scrub(text, user);
        accumulateStats(merged, res.categories());
        return res.scrubbedText();
    }

    private static void accumulateStats(Map<String, CategoryAccumulator> map, List<RedactedCategoryStat> stats) {
        if (stats == null) {
            return;
        }
        for (RedactedCategoryStat stat : stats) {
            if (stat == null || stat.category() == null) continue;
            CategoryAccumulator acc = map.computeIfAbsent(stat.category(), k -> new CategoryAccumulator());
            acc.count += Math.max(0, stat.count());
            if (stat.maskedExamples() != null) {
                for (String ex : stat.maskedExamples()) {
                    acc.addMaskedExample(ex);
                }
            }
        }
    }

    private static String cleanDisplay(String text) {
        if (text == null) {
            return "";
        }
        String withoutTokens = REDACTED_TOKEN_CLEANUP.matcher(text).replaceAll("");
        return withoutTokens
                .replaceAll("\\s*[|•]\\s*(?=[|•]|$)", "")
                .replaceAll("\\(\\s*\\)", "")
                .replaceAll("\\s{2,}", " ")
                .replaceAll("^[,;:\\-–•| ]+|[,;:\\-–•| ]+$", "")
                .trim();
    }

    private static String replacePattern(String input, Pattern pattern, String replacement, CategoryAccumulator acc) {
        Matcher matcher = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            String matched = matcher.group();
            acc.record(matched);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static String replaceLiteralIgnoreCase(String input, String literal, String replacement, CategoryAccumulator acc) {
        if (literal == null || literal.isBlank()) {
            return input;
        }
        Pattern pattern = Pattern.compile(Pattern.quote(literal), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        return replacePattern(input, pattern, replacement, acc);
    }

    private static String replaceWordBoundedIgnoreCase(String input, String token, String replacement, CategoryAccumulator acc) {
        if (token == null || token.isBlank()) {
            return input;
        }
        Pattern pattern = Pattern.compile(
                "(?<![\\p{L}\\d])" + Pattern.quote(token) + "(?![\\p{L}\\d])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        );
        return replacePattern(input, pattern, replacement, acc);
    }

    private static List<String> buildUserNameVariants(User user) {
        Set<String> variants = new LinkedHashSet<>();
        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
        String last = user.getLastName() != null ? user.getLastName().trim() : "";

        if (!first.isEmpty() && !last.isEmpty()) {
            addWithAsciiVariant(variants, last + " " + first);
            addWithAsciiVariant(variants, first + " " + last);
        }
        if (first.length() >= 3) {
            addWithAsciiVariant(variants, first);
        }
        if (last.length() >= 3) {
            addWithAsciiVariant(variants, last);
        }

        // Longest first so full name matches before partial name tokens
        List<String> sorted = new ArrayList<>(variants);
        sorted.sort((a, b) -> Integer.compare(b.length(), a.length()));
        return sorted;
    }

    private static void addWithAsciiVariant(Set<String> variants, String value) {
        String trimmed = value.trim();
        if (trimmed.length() >= 2) {
            variants.add(trimmed);
            String ascii = stripVietnameseDiacritics(trimmed);
            if (!ascii.equalsIgnoreCase(trimmed) && ascii.length() >= 2) {
                variants.add(ascii);
            }
        }
    }

    private static List<String> buildDobVariants(LocalDate dob) {
        return List.of(
                dob.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                dob.format(DateTimeFormatter.ofPattern("dd-MM-yyyy")),
                dob.format(DateTimeFormatter.ISO_LOCAL_DATE),
                dob.format(DateTimeFormatter.ofPattern("d/M/yyyy"))
        );
    }

    private static List<RedactedCategoryStat> emptyStats() {
        return List.of(
                new RedactedCategoryStat(CAT_IDENTITY_CONTACT, 0, List.of()),
                new RedactedCategoryStat(CAT_UNIVERSITY_PRESTIGE, 0, List.of()),
                new RedactedCategoryStat(CAT_ACADEMIC_GPA, 0, List.of()),
                new RedactedCategoryStat(CAT_DEMOGRAPHICS, 0, List.of()),
                new RedactedCategoryStat(CAT_PERSONAL_URLS, 0, List.of())
        );
    }

    static String maskForPreview(String raw) {
        if (raw == null || raw.isBlank()) {
            return "***";
        }
        String trimmed = raw.trim().replaceAll("\\s+", " ");
        if (trimmed.length() <= 4) {
            return trimmed.charAt(0) + "***";
        }
        if (trimmed.length() <= 10) {
            return trimmed.substring(0, 2) + "***" + trimmed.charAt(trimmed.length() - 1);
        }
        return trimmed.substring(0, 3) + "••••" + trimmed.substring(trimmed.length() - 2);
    }

    private static final class CategoryAccumulator {
        int count = 0;
        final Set<String> maskedExamples = new LinkedHashSet<>();

        void record(String matched) {
            count++;
            addMaskedExample(maskForPreview(matched));
        }

        void addMaskedExample(String masked) {
            if (masked != null && !masked.isBlank() && maskedExamples.size() < 5) {
                maskedExamples.add(masked);
            }
        }
    }
}
