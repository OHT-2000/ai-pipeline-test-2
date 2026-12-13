package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import testonly.http.TestEndpointsConfiguration;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-001")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "marketplace.idempotency.enabled=true")
@Import(TestEndpointsConfiguration.class)
@DisplayName("RULE-105: idempotency filter and store")
class IdempotencyFilterIntegrationTest extends AbstractIntegrationTest {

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
    @DisplayName("RULE-105: a repeated key with the same body replays the stored response")
    void repeatedKey_replaysStoredResponse() {
        String key = UUID.randomUUID().toString();

        Response first = post(key, "{}");
        Response second = post(key, "{}");

        assertThat(first.status()).isEqualTo(200);
        assertThat(second.status()).isEqualTo(200);
        assertThat(objectMapper.readTree(second.body())).isEqualTo(objectMapper.readTree(first.body()));
    }

    @Test
    @DisplayName("RULE-105: the same key with a different body returns 409 MARKETPLACE_IDEMPOTENCY_CONFLICT")
    void sameKeyDifferentBody_returns409() {
        String key = UUID.randomUUID().toString();

        post(key, "{}");
        Response conflict = post(key, "{\"different\":true}");

        assertThat(conflict.status()).isEqualTo(409);
        assertThat(objectMapper.readTree(conflict.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_IDEMPOTENCY_CONFLICT");
    }

    @Test
    @DisplayName("RULE-105: a mutating request without a key returns 400 MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED")
    void missingKey_returns400() {
        Response response = http.post("/api/v1/test/counter", "{}", Map.of("Content-Type", "application/json"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED");
    }

    @Test
    @DisplayName("RULE-105: safe requests do not require an idempotency key")
    void safeRequest_doesNotRequireKey() {
        Response response = http.get("/api/v1/health");

        assertThat(response.status()).isEqualTo(200);
    }

    private Response post(String key, String body) {
        return http.post("/api/v1/test/counter", body,
                Map.of("Content-Type", "application/json", "Idempotency-Key", key));
    }
}
