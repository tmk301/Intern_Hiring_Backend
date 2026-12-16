package com.internhiring.backend.service;

import com.internhiring.backend.entity.CvItem;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.util.Translator;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

@Service
@Slf4j
public class PdfTextExtractorService {

    public static final int MAX_PDF_BYTES = 5 * 1024 * 1024;
    public static final int MAX_PAGES = 10;
    public static final int MAX_EXTRACTED_CHARS = 25_000;
    public static final int MIN_EXTRACTABLE_CHARS = 20;
    private static final String EXPECTED_CV_PATH_PREFIX = "/storage/v1/object/public/cv/";

    private final RestClient restClient;
    private final String supabaseProjectRef;

    @Autowired
    public PdfTextExtractorService(
            @Value("${supabase.project-ref:hpcftizswcxosgcjoegt}") String supabaseProjectRef) {
        this(buildNoRedirectRestClient(), supabaseProjectRef);
    }

    public PdfTextExtractorService(RestClient restClient, String supabaseProjectRef) {
        this.restClient = restClient;
        this.supabaseProjectRef = supabaseProjectRef == null ? "" : supabaseProjectRef.trim();
    }

    public record ExtractedCvSource(String cvId, String cvUrl, String fileName, String extractedText) {
    }

    public ExtractedCvSource extractFromUserCv(User user, String cvId) {
        if (user == null || user.getCvList() == null || user.getCvList().isEmpty()) {
            throw new IllegalArgumentException(Translator.toLocale("error.no_cv"));
        }
        if (cvId == null || cvId.isBlank()) {
            throw new IllegalArgumentException(Translator.toLocale("cv.id.not_blank"));
        }

        CvItem cvItem = user.getCvList().stream()
                .filter(cv -> cv != null && cvId.equals(cv.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(Translator.toLocale("error.invalid_cv")));

        URI validatedUri = validateTrustedSupabaseCvUri(cvItem.getUrl());
        byte[] pdfBytes = downloadBoundedPdf(validatedUri);
        String text = extractTextFromBytes(pdfBytes);
        return new ExtractedCvSource(cvItem.getId(), cvItem.getUrl(), cvItem.getName(), text);
    }

    public String extractTextFromBytes(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0 || pdfBytes.length > MAX_PDF_BYTES) {
            throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
        }
        if (!hasPdfMagicHeader(pdfBytes)) {
            throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
        }

        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            if (document.isEncrypted()) {
                throw new IllegalArgumentException(Translator.toLocale("error.pdf_encrypted"));
            }
            int pageCount = document.getNumberOfPages();
            if (pageCount <= 0) {
                throw new IllegalArgumentException(Translator.toLocale("error.pdf_no_extractable_text"));
            }

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(1);
            stripper.setEndPage(Math.min(MAX_PAGES, pageCount));
            stripper.setSortByPosition(true);

            String raw = stripper.getText(document);
            String normalized = normalizeExtractedText(raw);
            if (normalized.length() < MIN_EXTRACTABLE_CHARS) {
                throw new IllegalArgumentException(Translator.toLocale("error.pdf_no_extractable_text"));
            }
            return normalized;
        } catch (InvalidPasswordException e) {
            throw new IllegalArgumentException(Translator.toLocale("error.pdf_encrypted"));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            log.warn("Failed to parse PDF document: {}", e.getMessage());
            throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
        }
    }

    URI validateTrustedSupabaseCvUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        int port = uri.getPort();
        String path = uri.getRawPath();

        if (scheme == null || !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }
        if (port != -1 && port != 443) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }

        String expectedHost = supabaseProjectRef.toLowerCase(Locale.ROOT) + ".supabase.co";
        if (supabaseProjectRef.isBlank() || host == null || !host.equalsIgnoreCase(expectedHost)) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }
        if (path == null || path.contains("..") || path.contains("%2e") || path.contains("%2E")
                || !uri.normalize().getPath().startsWith(EXPECTED_CV_PATH_PREFIX)) {
            throw new IllegalArgumentException(Translator.toLocale("error.cv_url_untrusted"));
        }
        return uri;
    }

    private byte[] downloadBoundedPdf(URI uri) {
        try {
            byte[] bytes = restClient.get()
                    .uri(uri)
                    .exchange((request, response) -> {
                        if (response.getStatusCode().is3xxRedirection()
                                || !response.getStatusCode().is2xxSuccessful()) {
                            throw new IllegalArgumentException(Translator.toLocale("error.cv_download_failed"));
                        }
                        try (InputStream in = response.getBody()) {
                            return readBounded(in, MAX_PDF_BYTES);
                        }
                    });
            if (bytes == null || bytes.length == 0) {
                throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
            }
            return bytes;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Failed to download CV PDF from storage: {}", e.getClass().getSimpleName());
            throw new IllegalArgumentException(Translator.toLocale("error.cv_download_failed"));
        }
    }

    private static byte[] readBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IllegalArgumentException(Translator.toLocale("error.pdf_invalid_or_too_large"));
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static boolean hasPdfMagicHeader(byte[] bytes) {
        if (bytes.length < 5) {
            return false;
        }
        String prefix = new String(bytes, 0, Math.min(bytes.length, 16), StandardCharsets.US_ASCII);
        return prefix.contains("%PDF-");
    }

    private static String normalizeExtractedText(String raw) {
        if (raw == null) {
            return "";
        }
        String cleaned = raw
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\p{Cntrl}&&[^\n\t]]", " ")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
        if (cleaned.length() > MAX_EXTRACTED_CHARS) {
            return cleaned.substring(0, MAX_EXTRACTED_CHARS);
        }
        return cleaned;
    }

    private static RestClient buildNoRedirectRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory).build();
    }
}
