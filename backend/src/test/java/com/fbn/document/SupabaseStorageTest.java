package com.fbn.document;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Talks to a fake Supabase Storage API on localhost and checks paths, auth headers and round-trip content. */
class SupabaseStorageTest {
    private HttpServer server;
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final Map<String, String> lastHeaders = new ConcurrentHashMap<>();
    private String base;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/object/", ex -> {
            String path = ex.getRequestURI().getRawPath();
            lastHeaders.put("apikey", String.valueOf(ex.getRequestHeaders().getFirst("apikey")));
            lastHeaders.put("auth", String.valueOf(ex.getRequestHeaders().getFirst("Authorization")));
            lastHeaders.put("type", String.valueOf(ex.getRequestHeaders().getFirst("Content-Type")));
            if (!"Bearer test-secret".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                ex.sendResponseHeaders(401, -1);
            } else if ("POST".equals(ex.getRequestMethod())) {
                objects.put(path, ex.getRequestBody().readAllBytes());
                byte[] ok = "{\"Key\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, ok.length);
                ex.getResponseBody().write(ok);
            } else if (objects.containsKey(path)) {
                byte[] body = objects.get(path);
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
            } else {
                ex.sendResponseHeaders(404, -1);
            }
            ex.close();
        });
        server.start();
        base = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void uploadsAndDownloadsWithServiceKey() throws Exception {
        var storage = new SupabaseStorage(base + "/", "test-secret", "fbn-documents");
        byte[] pdf = "%PDF-1.7 demo".getBytes(StandardCharsets.UTF_8);
        storage.put("group-1/v1-abc.pdf", pdf, "application/pdf");

        assertThat(objects).containsKey("/storage/v1/object/fbn-documents/group-1/v1-abc.pdf");
        assertThat(lastHeaders.get("apikey")).isEqualTo("test-secret");
        assertThat(lastHeaders.get("type")).isEqualTo("application/pdf");
        try (var in = storage.get("group-1/v1-abc.pdf")) {
            assertThat(in.readAllBytes()).isEqualTo(pdf);
        }
        assertThat(storage.name()).isEqualTo("supabase");
    }

    @Test
    void reportsErrorsWithoutLeakingTheKey() {
        var wrongKey = new SupabaseStorage(base, "wrong", "fbn-documents");
        assertThatThrownBy(() -> wrongKey.put("a/b.pdf", new byte[]{1}, "application/pdf"))
                .hasMessageContaining("HTTP 401").hasMessageNotContaining("wrong");
        var storage = new SupabaseStorage(base, "test-secret", "fbn-documents");
        assertThatThrownBy(() -> storage.get("missing/file.pdf")).hasMessageContaining("HTTP 404");
    }

    @Test
    void rejectsBadConfigurationAndKeys() {
        assertThatThrownBy(() -> new SupabaseStorage("", "k", "b")).hasMessageContaining("SUPABASE_URL");
        assertThatThrownBy(() -> new SupabaseStorage("http://example.org", "k", "b")).hasMessageContaining("https://");
        var storage = new SupabaseStorage(base, "test-secret", "fbn-documents");
        assertThatThrownBy(() -> storage.get("../secret")).isInstanceOf(IllegalArgumentException.class);
    }
}
