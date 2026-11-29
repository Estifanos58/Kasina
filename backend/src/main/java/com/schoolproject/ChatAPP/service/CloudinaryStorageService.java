package com.schoolproject.ChatAPP.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class CloudinaryStorageService {

    private static final Logger logger = LoggerFactory.getLogger(CloudinaryStorageService.class);
    private static final String CLOUDINARY_UPLOAD_URL_TEMPLATE = "https://api.cloudinary.com/v1_1/%s/auto/upload";

    private final String storageProvider;
    private final String cloudName;
    private final String apiKey;
    private final String apiSecret;
    private final String folder;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public CloudinaryStorageService(
            @Value("${storage.provider:local}") String storageProvider,
            @Value("${cloudinary.cloud-name:}") String cloudName,
            @Value("${cloudinary.api-key:}") String apiKey,
            @Value("${cloudinary.api-secret:}") String apiSecret,
            @Value("${cloudinary.folder:kasina}") String folder) {
        this(
                storageProvider,
                cloudName,
                apiKey,
                apiSecret,
                folder,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build(),
                new ObjectMapper()
        );
    }

    CloudinaryStorageService(
            String storageProvider,
            String cloudName,
            String apiKey,
            String apiSecret,
            String folder,
            HttpClient httpClient,
            ObjectMapper objectMapper) {
        this.storageProvider = trimOrEmpty(storageProvider);
        this.cloudName = trimOrEmpty(cloudName);
        this.apiKey = trimOrEmpty(apiKey);
        this.apiSecret = trimOrEmpty(apiSecret);
        this.folder = trimOrEmpty(folder);
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    public boolean isCloudinaryEnabled() {
        return "cloudinary".equalsIgnoreCase(storageProvider);
    }

    public UploadResult upload(MultipartFile file, String sanitizedFilename, String mimeType) throws IOException {
        if (cloudName.isEmpty() || apiKey.isEmpty() || apiSecret.isEmpty()) {
            throw new IllegalStateException("Cloudinary storage is enabled but credentials are not configured.");
        }

        long timestamp = Instant.now().getEpochSecond();
        String publicId = UUID.randomUUID().toString();

        Map<String, String> paramsToSign = new TreeMap<>();
        if (!folder.isEmpty()) {
            paramsToSign.put("folder", folder);
        }
        paramsToSign.put("public_id", publicId);
        paramsToSign.put("timestamp", String.valueOf(timestamp));

        String signature = generateSignature(paramsToSign, apiSecret);
        String boundary = "----KasinaBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] body = buildMultipartBody(
                boundary,
                paramsToSign,
                signature,
                file.getBytes(),
                sanitizedFilename,
                mimeType
        );

        String uploadUrl = String.format(CLOUDINARY_UPLOAD_URL_TEMPLATE, cloudName);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(uploadUrl))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Cloudinary upload interrupted", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            logger.error("Cloudinary upload failed with HTTP {}: {}", response.statusCode(), response.body());
            throw new IOException("Cloudinary upload failed with HTTP " + response.statusCode());
        }

        JsonNode json = objectMapper.readTree(response.body());
        String secureUrl = json.path("secure_url").asText("");
        if (secureUrl.isEmpty()) {
            secureUrl = json.path("url").asText("");
        }
        if (secureUrl.isEmpty()) {
            throw new IOException("Cloudinary response did not include secure_url");
        }
        String returnedPublicId = json.path("public_id").asText(publicId);
        return new UploadResult(secureUrl, returnedPublicId);
    }

    static String generateSignature(Map<String, String> sortedParams, String apiSecret) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        sb.append(apiSecret);

        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 algorithm unavailable", e);
        }
    }

    private byte[] buildMultipartBody(
            String boundary,
            Map<String, String> signedParams,
            String signature,
            byte[] fileBytes,
            String filename,
            String contentType) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeFormField(out, boundary, "api_key", apiKey);
        writeFormField(out, boundary, "signature", signature);
        for (Map.Entry<String, String> entry : signedParams.entrySet()) {
            writeFormField(out, boundary, entry.getKey(), entry.getValue());
        }

        String safeFilename = (filename == null || filename.isBlank()) ? "attachment" : filename.replace("\"", "_");
        String safeContentType = (contentType == null || contentType.isBlank()) ? "application/octet-stream" : contentType;

        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + safeFilename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + safeContentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(fileBytes);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static void writeFormField(ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private static String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public static class UploadResult {
        private final String secureUrl;
        private final String publicId;

        public UploadResult(String secureUrl, String publicId) {
            this.secureUrl = secureUrl;
            this.publicId = publicId;
        }

        public String getSecureUrl() {
            return secureUrl;
        }

        public String getPublicId() {
            return publicId;
        }
    }
}
