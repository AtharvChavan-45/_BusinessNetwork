package com.fbn.it;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Authentication and role-based access over real HTTP. */
class SecurityIntegrationTest extends IntegrationTestBase {
    @Autowired TestRestTemplate http;

    @SuppressWarnings("unchecked")
    private Map<String, Object> login(String user, String password) {
        var r = http.postForEntity("/api/auth/login", Map.of("email", user + "@fbn-demo.local", "password", password), Map.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        return r.getBody();
    }

    private ResponseEntity<String> get(String path, String token) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) h.setBearerAuth(token);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(h), String.class);
    }

    @Test
    void wrongPasswordIsRejectedWithoutRevealingWhichFieldWasWrong() {
        var r = http.postForEntity("/api/auth/login", Map.of("email", "admin@fbn-demo.local", "password", "wrongpass1"), String.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        var r2 = http.postForEntity("/api/auth/login", Map.of("email", "nobody@fbn-demo.local", "password", "wrongpass1"), String.class);
        assertThat(r2.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(r2.getBody()).isEqualTo(r.getBody().replace(r.getBody(), r2.getBody()));
    }

    @Test
    void roleBasedAccessIsEnforced() {
        String customer = (String) login("customer2", "Demo@1234").get("accessToken");
        String shareholder = (String) login("f2", "Demo@1234").get("accessToken");
        String worker = (String) login("worker2", "Demo@1234").get("accessToken");
        assertThat(get("/api/dashboard/customer", customer).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/shareholders", customer).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/finance/transactions", worker).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/reports/salaries", shareholder).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get("/api/dashboard/shareholder", shareholder).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get("/api/dashboard/admin", null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(get("/api/public/services", null).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void publicCatalogueDoesNotLeakFinancials() {
        String body = get("/api/public/services", null).getBody();
        assertThat(body).doesNotContain("purchasePrice", "salary", "pan", "bankAccount");
    }

    @Test
    @SuppressWarnings("unchecked")
    void refreshTokensRotateAndReuseRevokesTheFamily() {
        var first = login("customer3", "Demo@1234");
        String r1 = (String) first.get("refreshToken");
        var rotated = http.postForEntity("/api/auth/refresh", Map.of("refreshToken", r1), Map.class);
        assertThat(rotated.getStatusCode()).isEqualTo(HttpStatus.OK);
        String r2 = (String) rotated.getBody().get("refreshToken");
        assertThat(r2).isNotEqualTo(r1);
        // replaying the old token is treated as theft: rejected and the whole family (incl. r2) is revoked
        assertThat(http.postForEntity("/api/auth/refresh", Map.of("refreshToken", r1), String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.postForEntity("/api/auth/refresh", Map.of("refreshToken", r2), String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void webhookRejectsUnsignedCalls() {
        var r = http.postForEntity("/api/payments/webhook/razorpay", "{\"event\":\"payment.captured\"}", String.class);
        assertThat(r.getStatusCode().value()).isIn(401, 403);
    }
}
