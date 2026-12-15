package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.util.Translator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class GitHubRepoAnalyzerService {

    private static final String DEFAULT_API_BASE_URL = "https://api.github.com";
    private static final int MAX_CACHE_ENTRIES = 500;

    private static final Pattern GITHUB_REPO_URL_PATTERN = Pattern.compile(
            "^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\\.git|/.*)?$"
    );

    private static final Set<String> IGNORED_DIR_SEGMENTS = Set.of(
            "node_modules", "dist", "build", "target", ".git", ".idea", ".vscode",
            "vendor", "venv", ".venv", "__pycache__", "coverage", ".next", "out"
    );

    private static final Set<String> IGNORED_FILES = Set.of(
            "package-lock.json", "pnpm-lock.yaml", "yarn.lock", "poetry.lock", "cargo.lock", "composer.lock"
    );

    private static final Map<String, String> EXTENSION_TO_TECH = Map.ofEntries(
            Map.entry(".java", "Java"),
            Map.entry(".kt", "Kotlin"),
            Map.entry(".ts", "TypeScript"),
            Map.entry(".tsx", "React / TypeScript"),
            Map.entry(".js", "JavaScript"),
            Map.entry(".jsx", "React"),
            Map.entry(".py", "Python"),
            Map.entry(".go", "Go"),
            Map.entry(".cs", "C#"),
            Map.entry(".rs", "Rust"),
            Map.entry(".sql", "SQL"),
            Map.entry(".dart", "Flutter / Dart"),
            Map.entry(".php", "PHP"),
            Map.entry(".rb", "Ruby"),
            Map.entry(".swift", "Swift"),
            Map.entry(".vue", "Vue")
    );

    private static final ObjectMapper FALLBACK_MAPPER = new ObjectMapper();

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final CvBiasScrubber cvBiasScrubber;
    private final String githubToken;
    private final int maxFilesAnalyzed;
    private final int maxCharsPerFile;
    private final long cacheTtlMinutes;
    private final Clock clock;
    private final ConcurrentHashMap<String, CachedRepoAnalysis> cache = new ConcurrentHashMap<>();

    @Autowired
    public GitHubRepoAnalyzerService(
            ObjectMapper objectMapper,
            CvBiasScrubber cvBiasScrubber,
            @Value("${github.api-base-url:https://api.github.com}") String apiBaseUrl,
            @Value("${github.token:}") String githubToken,
            @Value("${github.connect-timeout-ms:2500}") long connectTimeoutMs,
            @Value("${github.read-timeout-ms:5000}") long readTimeoutMs,
            @Value("${github.max-files-analyzed:6}") int maxFilesAnalyzed,
            @Value("${github.max-chars-per-file:3500}") int maxCharsPerFile,
            @Value("${github.cache-ttl-minutes:15}") long cacheTtlMinutes) {
        this(
                buildRestClient(apiBaseUrl, connectTimeoutMs, readTimeoutMs),
                objectMapper,
                cvBiasScrubber,
                githubToken,
                maxFilesAnalyzed,
                maxCharsPerFile,
                cacheTtlMinutes,
                Clock.systemUTC()
        );
    }

    public GitHubRepoAnalyzerService(
            RestClient restClient,
            ObjectMapper objectMapper,
            CvBiasScrubber cvBiasScrubber,
            String githubToken,
            int maxFilesAnalyzed,
            int maxCharsPerFile,
            long cacheTtlMinutes,
            Clock clock) {
        this.restClient = restClient;
        this.objectMapper = objectMapper != null ? objectMapper : FALLBACK_MAPPER;
        this.cvBiasScrubber = cvBiasScrubber;
        this.githubToken = githubToken == null ? "" : githubToken.trim();
        this.maxFilesAnalyzed = Math.max(1, maxFilesAnalyzed);
        this.maxCharsPerFile = Math.max(500, maxCharsPerFile);
        this.cacheTtlMinutes = Math.max(1L, cacheTtlMinutes);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public record RepoCoordinates(String owner, String repo, String canonicalUrl) {
    }

    public record AnalyzedRepoArtifact(
            String canonicalUrl,
            String originalTitle,
            String blindTitle,
            List<String> techStack,
            String anonymousArchitectureDigest,
            String analyzedContextInternal,
            int analyzedFileCount
    ) {
    }

    public RepoCoordinates parseAndValidateRepoUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_url_invalid"));
        }
        Matcher matcher = GITHUB_REPO_URL_PATTERN.matcher(rawUrl.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_url_invalid"));
        }
        String owner = matcher.group(1);
        String repo = matcher.group(2);
        if (owner.equals(".") || owner.equals("..") || repo.equals(".") || repo.equals("..")
                || owner.length() > 100 || repo.length() > 100) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_url_invalid"));
        }
        return new RepoCoordinates(owner, repo, "https://github.com/" + owner + "/" + repo);
    }

    public AnalyzedRepoArtifact analyzeRepo(String rawUrl, User candidate) {
        RepoCoordinates coords = parseAndValidateRepoUrl(rawUrl);
        String cacheKey = (coords.owner() + "/" + coords.repo()).toLowerCase(Locale.ROOT);
        Instant now = Instant.now(clock);

        CachedRepoAnalysis cached = cache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return scrubForCandidate(cached.rawAnalysis(), coords, candidate);
        }

        RawRepoFetch raw = fetchFromGitHub(coords);
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            cache.clear();
        }
        cache.put(cacheKey, new CachedRepoAnalysis(raw, now.plusSeconds(cacheTtlMinutes * 60L)));
        return scrubForCandidate(raw, coords, candidate);
    }

    private RawRepoFetch fetchFromGitHub(RepoCoordinates coords) {
        JsonNode repoMeta = getGitHubJson("/repos/{owner}/{repo}", coords.owner(), coords.repo());
        if (repoMeta == null || !repoMeta.isObject()) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_repo_unavailable"));
        }
        if (repoMeta.path("private").asBoolean(false)) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_repo_unavailable"));
        }

        String defaultBranch = repoMeta.path("default_branch").asText("main");
        if (defaultBranch == null || defaultBranch.isBlank()) {
            defaultBranch = "main";
        }
        String primaryLanguage = repoMeta.path("language").asText("");
        String description = repoMeta.path("description").asText("");

        JsonNode treeRoot = getGitHubJson("/repos/{owner}/{repo}/git/trees/{branch}?recursive=1",
                coords.owner(), coords.repo(), defaultBranch);
        JsonNode treeArray = treeRoot != null ? treeRoot.path("tree") : null;

        List<TreeBlob> candidateBlobs = new ArrayList<>();
        int totalSourceFiles = 0;
        Set<String> detectedTech = new LinkedHashSet<>();
        if (primaryLanguage != null && !primaryLanguage.isBlank()) {
            detectedTech.add(primaryLanguage);
        }

        if (treeArray != null && treeArray.isArray()) {
            for (JsonNode entry : treeArray) {
                if (!"blob".equals(entry.path("type").asText())) continue;
                String path = entry.path("path").asText("");
                int size = entry.path("size").asInt(0);
                if (path.isBlank() || isIgnoredPath(path)) continue;

                String ext = extractExtension(path);
                if (EXTENSION_TO_TECH.containsKey(ext)) {
                    totalSourceFiles++;
                    detectedTech.add(EXTENSION_TO_TECH.get(ext));
                }

                int priority = scoreFilePriority(path, size);
                if (priority > 0) {
                    candidateBlobs.add(new TreeBlob(path, size, priority));
                }
            }
        }

        candidateBlobs.sort(Comparator.comparingInt(TreeBlob::priority).reversed()
                .thenComparing(Comparator.comparingInt((TreeBlob b) -> Math.min(b.size(), 12_000)).reversed())
                .thenComparing(TreeBlob::path));

        long nonControllerCount = candidateBlobs.stream()
                .filter(b -> !isControllerPath(b.path()))
                .count();
        int maxControllers = nonControllerCount > 0 ? Math.min(2, maxFilesAnalyzed) : maxFilesAnalyzed;

        List<FetchedFile> fetchedFiles = new ArrayList<>();
        boolean readmeIncluded = false;
        int controllerCount = 0;
        for (TreeBlob blob : candidateBlobs) {
            if (fetchedFiles.size() >= maxFilesAnalyzed) break;
            boolean isReadme = blob.path().toLowerCase(Locale.ROOT).endsWith("readme.md");
            if (isReadme && readmeIncluded) continue;
            boolean isController = isControllerPath(blob.path());
            if (isController && controllerCount >= maxControllers) continue;

            String content = fetchFileContent(coords.owner(), coords.repo(), blob.path(), defaultBranch);
            if (content != null && !content.isBlank()) {
                if (isReadme) readmeIncluded = true;
                if (isController) controllerCount++;
                String truncated = content.length() > maxCharsPerFile
                        ? content.substring(0, maxCharsPerFile)
                        : content;
                fetchedFiles.add(new FetchedFile(blob.path(), truncated));
            }
        }

        if (fetchedFiles.isEmpty()) {
            throw new IllegalArgumentException(Translator.toLocale("error.github_repo_empty"));
        }

        return new RawRepoFetch(
                defaultBranch,
                primaryLanguage,
                description,
                totalSourceFiles,
                List.copyOf(detectedTech),
                List.copyOf(fetchedFiles)
        );
    }

    private AnalyzedRepoArtifact scrubForCandidate(RawRepoFetch raw, RepoCoordinates coords, User candidate) {
        List<String> sensitiveTokens = List.of(coords.owner(), coords.repo());

        StringBuilder contextBuilder = new StringBuilder();
        Map<String, Integer> moduleCounts = new LinkedHashMap<>();
        List<String> sanitizedFilePaths = new ArrayList<>();

        for (FetchedFile file : raw.files()) {
            String safePath = sanitizePath(file.path(), coords.owner(), coords.repo());
            sanitizedFilePaths.add(safePath);

            String topModule = extractModuleGroup(safePath);
            moduleCounts.merge(topModule, 1, Integer::sum);

            String scrubbedCode = cvBiasScrubber.scrub(file.content(), candidate, sensitiveTokens).scrubbedText();
            contextBuilder.append("=== FILE: ").append(safePath).append(" ===\n")
                    .append(scrubbedCode)
                    .append("\n\n");
        }

        boolean vietnamese = "vi".equalsIgnoreCase(LocaleContextHolder.getLocale().getLanguage());
        List<String> techStack = raw.techStack().isEmpty() ? List.of("Software Engineering") : raw.techStack();
        String primaryStackLabel = String.join(" + ", techStack.subList(0, Math.min(3, techStack.size())));
        String blindTitle = vietnamese
                ? "Kiến trúc kho mã nguồn xác thực (" + primaryStackLabel + ")"
                : "Verified Repository Architecture (" + primaryStackLabel + ")";

        String scrubbedDescription = raw.description() != null && !raw.description().isBlank()
                ? cvBiasScrubber.scrub(raw.description(), candidate, sensitiveTokens).scrubbedText()
                : "";

        StringBuilder digest = new StringBuilder();
        if (vietnamese) {
            digest.append("## Tóm tắt kiến trúc kho mã nguồn ẩn danh\n");
            digest.append("- **Công nghệ chính:** ").append(String.join(", ", techStack)).append("\n");
            digest.append("- **Tệp mã nguồn ghi nhận:** ").append(Math.max(raw.totalSourceFiles(), raw.files().size()))
                    .append(" (Phân tích chuyên sâu: ").append(raw.files().size()).append(" tệp cốt lõi)\n");
            if (!scrubbedDescription.isBlank()) {
                digest.append("- **Phạm vi dự án:** ").append(scrubbedDescription).append("\n");
            }
            digest.append("\n### Các tệp cốt lõi đã phân tích\n");
            for (String path : sanitizedFilePaths) {
                digest.append("- `").append(path).append("`\n");
            }
            if (!moduleCounts.isEmpty()) {
                digest.append("\n### Các tầng kiến trúc phát hiện\n");
                for (Map.Entry<String, Integer> entry : moduleCounts.entrySet()) {
                    digest.append("- ").append(localizeModuleGroup(entry.getKey())).append(" (").append(entry.getValue()).append(")\n");
                }
            }
        } else {
            digest.append("## Anonymous Repository Architecture Digest\n");
            digest.append("- **Primary Stack:** ").append(String.join(", ", techStack)).append("\n");
            digest.append("- **Indexed Source Files:** ").append(Math.max(raw.totalSourceFiles(), raw.files().size()))
                    .append(" (Deep-inspected: ").append(raw.files().size()).append(" core files)\n");
            if (!scrubbedDescription.isBlank()) {
                digest.append("- **Project Scope:** ").append(scrubbedDescription).append("\n");
            }
            digest.append("\n### Inspected Core Modules\n");
            for (String path : sanitizedFilePaths) {
                digest.append("- `").append(path).append("`\n");
            }
            if (!moduleCounts.isEmpty()) {
                digest.append("\n### Architectural Layers Detected\n");
                for (Map.Entry<String, Integer> entry : moduleCounts.entrySet()) {
                    digest.append("- ").append(entry.getKey()).append(" (").append(entry.getValue()).append(")\n");
                }
            }
        }

        return new AnalyzedRepoArtifact(
                coords.canonicalUrl(),
                coords.owner() + "/" + coords.repo(),
                blindTitle,
                techStack,
                digest.toString().trim(),
                contextBuilder.toString().trim(),
                raw.files().size()
        );
    }

    private JsonNode getGitHubJson(String uriTemplate, Object... uriVars) {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(uriTemplate, uriVars)
                    .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header(HttpHeaders.USER_AGENT, "InternHiring-AuthenticityVerifier/1.0");
            if (!githubToken.isBlank()) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + githubToken);
            }
            String body = spec.retrieve().body(String.class);
            if (body == null || body.isBlank()) {
                return null;
            }
            return objectMapper.readTree(body);
        } catch (Exception ex) {
            log.warn("GitHub API call failed for {}: {}", uriTemplate, ex.getClass().getSimpleName());
            throw new IllegalArgumentException(Translator.toLocale("error.github_repo_unavailable"));
        }
    }

    private String fetchFileContent(String owner, String repo, String path, String branch) {
        try {
            String[] segments = path.split("/");
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/repos/{owner}/{repo}/contents");
                        for (String segment : segments) {
                            if (!segment.isEmpty()) {
                                builder.pathSegment(segment);
                            }
                        }
                        return builder.queryParam("ref", branch).build(owner, repo);
                    })
                    .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header(HttpHeaders.USER_AGENT, "InternHiring-AuthenticityVerifier/1.0");
            if (!githubToken.isBlank()) {
                spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + githubToken);
            }
            String body = spec.retrieve().body(String.class);
            if (body == null || body.isBlank()) {
                return null;
            }
            JsonNode node = objectMapper.readTree(body);
            String encoded = node.path("content").asText("");
            String encoding = node.path("encoding").asText("");
            if ("base64".equalsIgnoreCase(encoding) && !encoded.isBlank()) {
                byte[] decoded = Base64.getMimeDecoder().decode(encoded);
                return new String(decoded, StandardCharsets.UTF_8);
            }
            return encoded;
        } catch (Exception ex) {
            log.debug("Skipping GitHub file {} due to {}", path, ex.getClass().getSimpleName());
            return null;
        }
    }

    private static boolean isIgnoredPath(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        for (String seg : lower.split("/")) {
            if (IGNORED_DIR_SEGMENTS.contains(seg)) {
                return true;
            }
        }
        String fileName = lower.contains("/") ? lower.substring(lower.lastIndexOf('/') + 1) : lower;
        if (IGNORED_FILES.contains(fileName)) {
            return true;
        }
        return lower.endsWith(".min.js") || lower.endsWith(".map") || lower.endsWith(".png")
                || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".svg")
                || lower.endsWith(".ico") || lower.endsWith(".pdf") || lower.endsWith(".zip")
                || lower.endsWith(".jar") || lower.endsWith(".class") || lower.endsWith(".woff2");
    }

    private static boolean isControllerPath(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.contains("controller") || lower.contains("/routes/") || lower.contains("router");
    }

    private static int scoreFilePriority(String path, int size) {
        if (size < 80 || size > 60_000) {
            return 0;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith("readme.md")) {
            return 35;
        }
        String ext = extractExtension(lower);
        if (!EXTENSION_TO_TECH.containsKey(ext)) {
            return 0;
        }
        if (lower.contains("test") || lower.contains("spec") || lower.contains("mock")) {
            return 25;
        }
        // Prioritize core business logic / domain engines ahead of thin controllers and repositories
        if (lower.contains("service") || lower.contains("usecase") || lower.contains("engine")
                || lower.contains("analyzer") || lower.contains("processor") || lower.contains("manager")
                || lower.contains("security") || lower.contains("/hooks/use") || lower.contains("store")
                || lower.contains("reducer")) {
            return 120;
        }
        if (lower.contains("features/") || lower.contains("handler") || lower.contains("provider")
                || lower.contains("context")) {
            return 105;
        }
        if (lower.contains("controller") || lower.contains("route")) {
            return 85;
        }
        if (lower.contains("repository") || lower.contains("migration") || lower.endsWith(".sql")) {
            return 75;
        }
        if (lower.startsWith("src/") || lower.contains("/src/")) {
            return 65;
        }
        return 55;
    }

    private static String extractExtension(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0 || dot < path.lastIndexOf('/')) {
            return "";
        }
        return path.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static String sanitizePath(String path, String owner, String repo) {
        String safe = path;
        if (owner != null && owner.length() >= 2) {
            safe = safe.replaceAll("(?i)" + Pattern.quote(owner), "project");
        }
        if (repo != null && repo.length() >= 2) {
            safe = safe.replaceAll("(?i)" + Pattern.quote(repo), "workspace");
        }
        return safe;
    }

    private static String extractModuleGroup(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.contains("controller") || lower.contains("route") || lower.contains("api")) return "API / Controller Layer";
        if (lower.contains("service") || lower.contains("usecase") || lower.contains("domain")) return "Business Logic / Service Layer";
        if (lower.contains("repository") || lower.contains("migration") || lower.endsWith(".sql")) return "Data Access & Schema Layer";
        if (lower.contains("component") || lower.contains("page") || lower.contains("hook") || lower.endsWith(".tsx")) return "Frontend UI / Hooks Layer";
        if (lower.endsWith("readme.md")) return "Documentation";
        return "Core Application Module";
    }

    private static String localizeModuleGroup(String englishGroup) {
        return switch (englishGroup) {
            case "API / Controller Layer" -> "Tầng API / Điều phối";
            case "Business Logic / Service Layer" -> "Tầng nghiệp vụ / Xử lý";
            case "Data Access & Schema Layer" -> "Tầng truy xuất dữ liệu & Lược đồ";
            case "Frontend UI / Hooks Layer" -> "Tầng giao diện người dùng";
            case "Documentation" -> "Tài liệu dự án";
            default -> "Module ứng dụng cốt lõi";
        };
    }

    private static RestClient buildRestClient(String baseUrl, long connectTimeoutMs, long readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.max(100L, connectTimeoutMs)));
        factory.setReadTimeout(Duration.ofMillis(Math.max(100L, readTimeoutMs)));
        String effectiveBaseUrl = (baseUrl == null || baseUrl.isBlank()) ? DEFAULT_API_BASE_URL : baseUrl.trim();
        return RestClient.builder().requestFactory(factory).baseUrl(effectiveBaseUrl).build();
    }

    private record TreeBlob(String path, int size, int priority) {
    }

    private record FetchedFile(String path, String content) {
    }

    private record RawRepoFetch(
            String defaultBranch,
            String primaryLanguage,
            String description,
            int totalSourceFiles,
            List<String> techStack,
            List<FetchedFile> files
    ) {
    }

    private record CachedRepoAnalysis(RawRepoFetch rawAnalysis, Instant expiresAt) {
    }
}
