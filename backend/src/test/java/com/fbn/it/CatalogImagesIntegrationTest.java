package com.fbn.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Service / business photo galleries: demo photos are credited, only admins can edit, only https links accepted. */
class CatalogImagesIntegrationTest extends IntegrationTestBase {
    @Autowired TestRestTemplate http;
    @Autowired ObjectMapper mapper;

    private String token(String user) {
        var r = http.postForEntity("/api/auth/login", Map.of("email", user + "@fbn-demo.local", "password", "Demo@1234"), Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) r.getBody().get("accessToken");
    }

    private ResponseEntity<String> put(String path, String token, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange(path, HttpMethod.PUT, new HttpEntity<>(body, h), String.class);
    }

    private JsonNode publicServices() throws Exception {
        return mapper.readTree(http.getForObject("/api/public/services", String.class));
    }

    @Test
    void demoServicesAndBusinessesHaveCreditedHttpsPhotos() throws Exception {
        JsonNode services = publicServices();
        assertThat(services.size()).isGreaterThan(0);
        for (JsonNode s : services) {
            JsonNode images = s.path("images");
            assertThat(images.size()).as("photos for %s", s.path("serviceName").asText()).isGreaterThan(0);
            for (JsonNode i : images) {
                assertThat(i.path("url").asText()).startsWith("https://");
                assertThat(i.path("alt").asText()).isNotBlank();
                assertThat(i.path("credit").asText()).contains("Wikimedia Commons");
            }
        }
        JsonNode businesses = mapper.readTree(http.getForObject("/api/public/businesses", String.class));
        for (JsonNode b : businesses) {
            assertThat(b.path("images").size()).isGreaterThan(0);
            // the public view still hides financial fields
            assertThat(b.has("initialBudget")).isFalse();
        }
    }

    @Test
    void onlyAdminsCanEditAndOnlyHttpsIsAccepted() throws Exception {
        JsonNode service = publicServices().get(0);
        String serviceId = service.path("id").asText();
        Object original = Map.of("images", mapper.convertValue(service.path("images"), List.class));
        String path = "/api/services/" + serviceId + "/images";
        var good = Map.of("images", List.of(Map.of("url", "https://example.org/photo.jpg", "alt", "A test photo (Demo)",
                "credit", "Test credit")));

        assertThat(put(path, token("customer1"), good).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String admin = token("admin");
        var insecure = Map.of("images", List.of(Map.of("url", "http://example.org/photo.jpg", "alt", "x")));
        assertThat(put(path, admin, insecure).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        var noAlt = Map.of("images", List.of(Map.of("url", "https://example.org/photo.jpg", "alt", "")));
        assertThat(put(path, admin, noAlt).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        var ok = put(path, admin, good);
        assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode images = mapper.readTree(ok.getBody()).path("images");
        assertThat(images.size()).isEqualTo(1);
        assertThat(images.get(0).path("url").asText()).isEqualTo("https://example.org/photo.jpg");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'IMAGES_UPDATED' AND entity_id = ?::uuid",
                Long.class, serviceId)).isGreaterThan(0);

        // put the demo gallery back so other tests see the original photos
        assertThat(put(path, admin, original).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
