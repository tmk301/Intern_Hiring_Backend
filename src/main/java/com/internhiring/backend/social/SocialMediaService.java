package com.internhiring.backend.social;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.config.SupabaseConfig;
import com.internhiring.backend.exception.ResourceNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourceRegion;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
class SocialMediaService {
    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    static final long MAX_VIDEO_BYTES = 100L * 1024 * 1024;
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    static final long MAX_MESSAGE_ATTACHMENT_BYTES = 2L * 1024 * 1024;
    private static final long STREAM_CHUNK_BYTES = 2L * 1024 * 1024;

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif");
    private static final Set<String> ALLOWED_VIDEO_EXTENSIONS = Set.of(
            "mp4", "webm", "mov", "m4v", "ogg", "ogv", "mkv", "avi");
    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("^[a-fA-F0-9-]{36}(\\.[a-zA-Z0-9]{1,12})?$");

    private final NetworkStore db;
    private final SupabaseConfig supabaseConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestClient restClient = RestClient.create();
    private final AtomicBoolean bucketChecked = new AtomicBoolean(false);

    @Value("${social.media.bucket:social-media}")
    private String bucket;

    @Value("${social.media.local-dir:uploads/social-media}")
    private String localDirPath;

    @Value("${social.media.supabase-enabled:true}")
    private boolean supabaseEnabled;

    private static final long SUPABASE_DIRECT_MAX_BYTES = 49L * 1024 * 1024;

    record UploadedMedia(String kind, String url, String fileName, String contentType, long sizeBytes) {}
    private record LocalMeta(String kind, String fileName, String contentType) {}

    UploadedMedia upload(long viewerId, MultipartFile file, String rawKind) {
        db.requireActiveUser(viewerId);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("social.emptyFile");
        }
        String kind = normalizeKind(rawKind);
        long size = file.getSize();
        validateSize(kind, size);
        return storeMedia(viewerId, file, kind, size);
    }

    UploadedMedia uploadMessageMedia(long viewerId, MultipartFile file, String rawKind) {
        db.requireActiveUser(viewerId);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("social.emptyFile");
        }
        String kind = normalizeMessageKind(rawKind);
        long size = file.getSize();
        validateMessageAttachmentSize(size);
        return storeMedia(viewerId, file, kind, size);
    }

    private UploadedMedia storeMedia(long viewerId, MultipartFile file, String kind, long size) {
        String originalName = sanitizeDisplayName(file.getOriginalFilename());
        String ext = extractExtension(originalName);
        String contentType = resolveContentType(kind, file.getContentType(), ext);
        validateType(kind, contentType, ext);

        String storedKey = UUID.randomUUID() + (ext.isEmpty() ? "" : "." + ext);
        String url = tryUploadToSupabase(viewerId, storedKey, file, contentType);
        if (url == null) {
            url = saveLocally(storedKey, file, new LocalMeta(kind, originalName, contentType));
        }
        return new UploadedMedia(kind, url, originalName, contentType, size);
    }

    ResponseEntity<ResourceRegion> serveLocal(String storedKey, HttpHeaders requestHeaders) {
        if (storedKey == null || !SAFE_KEY_PATTERN.matcher(storedKey).matches()) {
            throw new ResourceNotFoundException("social.unavailable");
        }
        Path baseDir = Paths.get(localDirPath).toAbsolutePath().normalize();
        Path filePath = baseDir.resolve(storedKey).normalize();
        if (!filePath.startsWith(baseDir) || !Files.isRegularFile(filePath)) {
            throw new ResourceNotFoundException("social.unavailable");
        }

        LocalMeta meta = readLocalMeta(baseDir.resolve(storedKey + ".meta.json"), storedKey);
        Resource resource = new FileSystemResource(filePath);
        long contentLength;
        try {
            contentLength = resource.contentLength();
        } catch (IOException ex) {
            throw new ResourceNotFoundException("social.unavailable");
        }

        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(meta.contentType());
        } catch (Exception ignored) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.setCacheControl(CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePublic());
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        if ("FILE".equals(meta.kind())) {
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename(meta.fileName(), StandardCharsets.UTF_8)
                    .build());
        } else {
            headers.setContentDisposition(ContentDisposition.inline()
                    .filename(meta.fileName(), StandardCharsets.UTF_8)
                    .build());
        }

        List<HttpRange> ranges = requestHeaders == null ? List.of() : requestHeaders.getRange();
        if (ranges.isEmpty()) {
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentLength(contentLength)
                    .body(new ResourceRegion(resource, 0, contentLength));
        }

        HttpRange range = ranges.getFirst();
        long start = range.getRangeStart(contentLength);
        long end = range.getRangeEnd(contentLength);
        long rangeLength = Math.min(STREAM_CHUNK_BYTES, end - start + 1);
        ResourceRegion region = new ResourceRegion(resource, start, rangeLength);
        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                .headers(headers)
                .body(region);
    }

    static String normalizeKind(String rawKind) {
        if (rawKind == null) throw new IllegalArgumentException("social.invalidMediaKind");
        String upper = rawKind.trim().toUpperCase(Locale.ROOT);
        if (!upper.equals("IMAGE") && !upper.equals("VIDEO") && !upper.equals("FILE")) {
            throw new IllegalArgumentException("social.invalidMediaKind");
        }
        return upper;
    }

    static String normalizeMessageKind(String rawKind) {
        if (rawKind == null) throw new IllegalArgumentException("social.invalidMediaKind");
        String upper = rawKind.trim().toUpperCase(Locale.ROOT);
        if (!upper.equals("IMAGE") && !upper.equals("FILE")) {
            throw new IllegalArgumentException("social.invalidMediaKind");
        }
        return upper;
    }

    static void validateMessageAttachmentSize(long sizeBytes) {
        if (sizeBytes <= 0) throw new IllegalArgumentException("social.emptyFile");
        if (sizeBytes > MAX_MESSAGE_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("social.messageFileTooLarge");
        }
    }

    static boolean isSafeAttachmentUrl(String url) {
        return url.startsWith("/api/social/media/")
                || url.startsWith("https://")
                || url.startsWith("http://");
    }

    static void validateSize(String kind, long sizeBytes) {
        if (sizeBytes <= 0) throw new IllegalArgumentException("social.emptyFile");
        long max = switch (kind) {
            case "IMAGE" -> MAX_IMAGE_BYTES;
            case "VIDEO" -> MAX_VIDEO_BYTES;
            case "FILE" -> MAX_FILE_BYTES;
            default -> throw new IllegalArgumentException("social.invalidMediaKind");
        };
        if (sizeBytes > max) {
            throw new IllegalArgumentException("social.fileTooLarge");
        }
    }

    private static void validateType(String kind, String contentType, String ext) {
        String lower = contentType.toLowerCase(Locale.ROOT);
        switch (kind) {
            case "IMAGE" -> {
                if (!ALLOWED_IMAGE_TYPES.contains(lower)) {
                    throw new IllegalArgumentException("social.invalidMediaType");
                }
            }
            case "VIDEO" -> {
                if (!lower.startsWith("video/") && !ALLOWED_VIDEO_EXTENSIONS.contains(ext)) {
                    throw new IllegalArgumentException("social.invalidMediaType");
                }
            }
            case "FILE" -> {
                // Any file format is permitted up to 10MB.
            }
            default -> throw new IllegalArgumentException("social.invalidMediaKind");
        }
    }

    private static String resolveContentType(String kind, String rawContentType, String ext) {
        if (rawContentType != null && !rawContentType.isBlank()
                && !rawContentType.equalsIgnoreCase("application/octet-stream")) {
            return rawContentType.split(";")[0].trim();
        }
        if ("VIDEO".equals(kind)) {
            return switch (ext) {
                case "webm" -> "video/webm";
                case "mov" -> "video/quicktime";
                case "ogg", "ogv" -> "video/ogg";
                case "mkv" -> "video/x-matroska";
                default -> "video/mp4";
            };
        }
        if ("IMAGE".equals(kind)) {
            return switch (ext) {
                case "png" -> "image/png";
                case "webp" -> "image/webp";
                case "gif" -> "image/gif";
                case "jpg", "jpeg" -> "image/jpeg";
                default -> "application/octet-stream";
            };
        }
        return "application/octet-stream";
    }

    private static String sanitizeDisplayName(String raw) {
        if (raw == null || raw.isBlank()) return "attachment";
        String base = raw.replace("\\", "/");
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        base = base.replaceAll("[\\p{Cntrl}]", "").trim();
        if (base.isEmpty()) return "attachment";
        return base.length() > 255 ? base.substring(0, 255) : base;
    }

    private static String extractExtension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return ext.length() > 12 ? ext.substring(0, 12) : ext;
    }

    private boolean isSupabaseConfigured() {
        if (!supabaseEnabled) return false;
        String key = supabaseConfig.getServiceRoleKey();
        String ref = supabaseConfig.getProjectRef();
        return key != null && !key.isBlank() && !key.startsWith("${") && key.length() > 20
                && ref != null && !ref.isBlank();
    }

    private void ensureBucket() {
        if (bucketChecked.get()) return;
        synchronized (bucketChecked) {
            if (bucketChecked.get()) return;
            try {
                restClient.post()
                        .uri(supabaseConfig.getProjectUrl() + "/storage/v1/bucket")
                        .header("Authorization", "Bearer " + supabaseConfig.getServiceRoleKey())
                        .header("apikey", supabaseConfig.getServiceRoleKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of(
                                "id", bucket,
                                "name", bucket,
                                "public", true))
                        .exchange((req, res) -> res.getStatusCode().value());
            } catch (Exception ex) {
                log.debug("Supabase bucket ensure check returned: {}", ex.getMessage());
            }
            bucketChecked.set(true);
        }
    }

    private String tryUploadToSupabase(long viewerId, String storedKey, MultipartFile file, String contentType) {
        if (!isSupabaseConfigured() || file.getSize() > SUPABASE_DIRECT_MAX_BYTES) return null;
        try {
            ensureBucket();
            String objectPath = viewerId + "/" + storedKey;
            String uploadUrl = supabaseConfig.getProjectUrl() + "/storage/v1/object/" + bucket + "/" + objectPath;
            byte[] payload = file.getBytes();
            Integer status = restClient.post()
                    .uri(uploadUrl)
                    .header("Authorization", "Bearer " + supabaseConfig.getServiceRoleKey())
                    .header("apikey", supabaseConfig.getServiceRoleKey())
                    .header("x-upsert", "true")
                    .contentType(MediaType.parseMediaType(contentType))
                    .body(payload)
                    .exchange((req, res) -> res.getStatusCode().value());
            if (status != null && status >= 200 && status < 300) {
                return supabaseConfig.getProjectUrl() + "/storage/v1/object/public/" + bucket + "/" + objectPath;
            }
            log.warn("Supabase Storage upload returned HTTP {}; falling back to local media storage", status);
            return null;
        } catch (Exception ex) {
            log.warn("Supabase Storage upload failed ({}); falling back to local media storage", ex.getMessage());
            return null;
        }
    }

    private String saveLocally(String storedKey, MultipartFile file, LocalMeta meta) {
        try {
            Path baseDir = Paths.get(localDirPath).toAbsolutePath().normalize();
            Files.createDirectories(baseDir);
            Path target = baseDir.resolve(storedKey).normalize();
            if (!target.startsWith(baseDir)) {
                throw new IllegalArgumentException("social.invalidMediaType");
            }
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            Path metaPath = baseDir.resolve(storedKey + ".meta.json").normalize();
            objectMapper.writeValue(metaPath.toFile(), meta);
            return "/api/social/media/" + storedKey;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store uploaded media", ex);
        }
    }

    private LocalMeta readLocalMeta(Path metaPath, String fallbackName) {
        if (Files.isRegularFile(metaPath)) {
            try {
                return objectMapper.readValue(metaPath.toFile(), LocalMeta.class);
            } catch (IOException ignored) {
                // Fall back to extension inference.
            }
        }
        return new LocalMeta("FILE", fallbackName, "application/octet-stream");
    }
}
