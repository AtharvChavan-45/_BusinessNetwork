package com.fbn.document;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Stores documents in Supabase Storage through its HTTP API (free hosted option; no card needed).
 * Uses the project's secret / service_role key, which must stay on the server. The bucket must exist and be private.
 * The MinIO client cannot be used here because Supabase's S3 endpoint contains a path (/storage/v1/s3).
 */
final class SupabaseStorage implements StorageProvider {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String baseUrl;
    private final String key;
    private final String bucket;

    SupabaseStorage(String projectUrl, String serviceKey, String bucket) {
        if (projectUrl == null || projectUrl.isBlank() || serviceKey == null || serviceKey.isBlank()) {
            throw new IllegalStateException("STORAGE_PROVIDER=supabase needs SUPABASE_URL and SUPABASE_SERVICE_KEY");
        }
        URI u = URI.create(projectUrl.trim());
        if (!"https".equalsIgnoreCase(u.getScheme()) && !"localhost".equals(u.getHost()) && !"127.0.0.1".equals(u.getHost())) {
            throw new IllegalStateException("SUPABASE_URL must start with https://");
        }
        this.baseUrl = projectUrl.trim().replaceAll("/+$", "");
        this.key = serviceKey.trim();
        this.bucket = bucket;
    }

    private URI objectUri(String objectKey) {
        if (objectKey.contains("..") || objectKey.startsWith("/")) throw new IllegalArgumentException("Invalid storage key");
        String path = Arrays.stream(objectKey.split("/"))
                .map(p -> URLEncoder.encode(p, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
        return URI.create(baseUrl + "/storage/v1/object/" + URLEncoder.encode(bucket, StandardCharsets.UTF_8) + "/" + path);
    }

    private HttpRequest.Builder request(String objectKey) {
        return HttpRequest.newBuilder(objectUri(objectKey)).timeout(Duration.ofSeconds(60))
                .header("apikey", key)
                .header("Authorization", "Bearer " + key);
    }

    @Override
    public void put(String objectKey, byte[] content, String contentType) {
        HttpRequest req = request(objectKey)
                .header("Content-Type", contentType == null ? "application/octet-stream" : contentType)
                .header("x-upsert", "false")
                .POST(HttpRequest.BodyPublishers.ofByteArray(content)).build();
        HttpResponse<String> res = send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            throw new IllegalStateException("Could not store file in Supabase Storage (HTTP " + res.statusCode() + ")");
        }
    }

    @Override
    public InputStream get(String objectKey) {
        HttpResponse<byte[]> res = send(request(objectKey).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        if (res.statusCode() / 100 != 2) {
            throw new IllegalStateException("Could not read file from Supabase Storage (HTTP " + res.statusCode() + ")");
        }
        return new ByteArrayInputStream(res.body());
    }

    private <T> HttpResponse<T> send(HttpRequest req, HttpResponse.BodyHandler<T> handler) {
        try {
            return http.send(req, handler);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while contacting Supabase Storage", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not reach Supabase Storage: " + e.getMessage(), e);
        }
    }

    @Override
    public String name() { return "supabase"; }
}
