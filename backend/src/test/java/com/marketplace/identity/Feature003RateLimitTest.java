package com.marketplace.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-003")
@DisplayName("AC-169: identity rate limits return 429 with Retry-After")
@TestPropertySource(properties = "marketplace.auth.rate-limit-enabled=true")
class Feature003RateLimitTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private HttpTestClient http;

    @BeforeEach
    void setUp() {
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("AC-169: more than ten login attempts from one address returns 429")
    void login_isRateLimitedByAddress() {
        Response last = null;
        for (int attempt = 0; attempt < 11; attempt++) {
            last = post("/api/v1/auth/login", Map.of(
                    "email", "missing-" + UUID.randomUUID() + "@example.test",
                    "password", "Wrong-Password-9!"));
        }

        assertThat(last.status()).isEqualTo(429);
        assertThat(code(last)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(last.header("Retry-After")).isNotBlank();
    }

    @Test
    @Tag("regression")
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("CR-010: a client-supplied X-Forwarded-For does not bypass the per-address login limit")
    void login_spoofedForwardedForDoesNotBypassAddressLimit() {
        Response last = null;
        for (int attempt = 1; attempt <= 11; attempt++) {
            last = http.post("/api/v1/auth/login",
                    objectMapper.writeValueAsString(Map.of(
                            "email", "spoof-" + attempt + "-" + UUID.randomUUID() + "@example.test",
                            "password", "Wrong-Password-9!")),
                    Map.of("Content-Type", "application/json",
                            "X-Forwarded-For", "203.0.113." + attempt));
        }

        // The direct peer is not a trusted proxy, so the spoofed header is ignored and the eleventh
        // attempt from the same real address is limited (RULE-106, AC-169).
        assertThat(last.status()).isEqualTo(429);
        assertThat(code(last)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(last.header("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("AC-169: more than five registrations from one address returns 429")
    void registration_isRateLimitedByAddress() {
        Response last = null;
        for (int attempt = 0; attempt < 6; attempt++) {
            last = post("/api/v1/auth/register", registrationBody());
        }

        assertThat(last.status()).isEqualTo(429);
        assertThat(code(last)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(last.header("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("AC-169: more than three reset requests for one account returns 429")
    void passwordReset_isRateLimitedByAccount() {
        String email = "reset-" + UUID.randomUUID() + "@example.test";
        Response last = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            last = post("/api/v1/auth/password-reset/request", Map.of("email", email));
        }

        assertThat(last.status()).isEqualTo(429);
        assertThat(code(last)).isEqualTo("MARKETPLACE_RATE_LIMITED");
    }

    private Map<String, Object> registrationBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", "seller-" + UUID.randomUUID() + "@example.test");
        body.put("password", "Correct-Horse-Battery-9!");
        body.put("displayName", "Test Seller");
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("termsVersion", "2026-01-01");
        body.put("privacyVersion", "2026-01-01");
        return body;
    }

    private Response post(String path, Object body) {
        return http.post(path, objectMapper.writeValueAsString(body),
                Map.of("Content-Type", "application/json"));
    }

    private String code(Response response) {
        return objectMapper.readTree(response.body()).get("code").asText();
    }
    @Test
    @DisplayName("AC-169: more than five reset confirmations for one token returns 429")
    void resetConfirmation_isRateLimited() {
        for (int attempt = 0; attempt < 5; attempt++) {
            Response response = post("/api/v1/auth/password-reset/confirm",
                    Map.of("token", "not-a-real-token", "newPassword", "Another-Password-8!"));
            assertThat(response.status()).isEqualTo(400);
        }

        Response limited = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", "not-a-real-token", "newPassword", "Another-Password-8!"));

        assertThat(limited.status()).isEqualTo(429);
        assertThat(code(limited)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(limited.header("Retry-After")).isNotBlank();
    }

}
