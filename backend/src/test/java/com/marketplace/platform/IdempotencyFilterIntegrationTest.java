package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import testonly.http.TestEndpointsConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-001")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "marketplace.idempotency.enabled=true",
            "marketplace.idempotency.paths=/api/v1/test/counter,/api/v1/test/slow-counter"
        })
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

        Response first = post("/api/v1/test/counter", key, "{}");
        Response second = post("/api/v1/test/counter", key, "{}");

        assertThat(first.status()).isEqualTo(200);
        assertThat(second.status()).isEqualTo(200);
        assertThat(objectMapper.readTree(second.body())).isEqualTo(objectMapper.readTree(first.body()));
    }

    @Test
    @DisplayName("RULE-105: the same key with a different body returns 409 MARKETPLACE_IDEMPOTENCY_CONFLICT")
    void sameKeyDifferentBody_returns409() {
        String key = UUID.randomUUID().toString();

        post("/api/v1/test/counter", key, "{}");
        Response conflict = post("/api/v1/test/counter", key, "{\"different\":true}");

        assertThat(conflict.status()).isEqualTo(409);
        assertThat(objectMapper.readTree(conflict.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_IDEMPOTENCY_CONFLICT");
    }

    @Test
    @DisplayName("RULE-105: the same key on a different endpoint returns 409")
    void sameKeyDifferentEndpoint_returns409() {
        String key = UUID.randomUUID().toString();

        post("/api/v1/test/counter", key, "{}");
        Response conflict = post("/api/v1/test/slow-counter", key, "{}");

        assertThat(conflict.status()).isEqualTo(409);
        assertThat(objectMapper.readTree(conflict.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_IDEMPOTENCY_CONFLICT");
    }

    @Test
    @DisplayName("RULE-105: a configured mutating request without a key returns 400")
    void missingKey_returns400() {
        Response response = http.post("/api/v1/test/counter", "{}", Map.of("Content-Type", "application/json"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED");
    }

    @Test
    @DisplayName("RULE-105: a key that is not a UUID is rejected with 400 MARKETPLACE_VALIDATION_FAILED")
    void invalidKey_returns400() {
        Response response = post("/api/v1/test/counter", "not-a-uuid", "{}");

        assertThat(response.status()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(body.get("errors").get(0).get("field").asText()).isEqualTo("Idempotency-Key");
    }

    @Test
    @DisplayName("RULE-105: safe requests do not require an idempotency key")
    void safeRequest_doesNotRequireKey() {
        Response response = http.get("/api/v1/health");

        assertThat(response.status()).isEqualTo(200);
    }

    @Test
    @DisplayName("RULE-105: a POST outside the configured paths is unaffected")
    void nonMatchingPost_doesNotRequireKey() {
        Response response = http.post("/api/v1/test/validate", "{\"title\":\"ok\",\"quantity\":1}",
                Map.of("Content-Type", "application/json"));

        assertThat(response.status()).isEqualTo(204);
    }

    @Test
    @DisplayName("RULE-105: concurrent requests with the same key execute the handler once")
    void concurrentSameKey_executesOnce() throws Exception {
        String key = UUID.randomUUID().toString();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Response> first = pool.submit(() -> {
                start.await();
                return post("/api/v1/test/slow-counter", key, "{}");
            });
            Future<Response> second = pool.submit(() -> {
                start.await();
                return post("/api/v1/test/slow-counter", key, "{}");
            });
            start.countDown();

            List<Response> responses = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));
            assertThat(responses).allSatisfy(response -> assertThat(response.status()).isIn(200, 409));
            assertThat(responses.stream().filter(response -> response.status() == 200).count())
                    .isGreaterThanOrEqualTo(1);

            Response count = http.get("/api/v1/test/slow-counter/count");
            assertThat(objectMapper.readTree(count.body()).get("count").asInt()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private Response post(String path, String key, String body) {
        return http.post(path, body, Map.of("Content-Type", "application/json", "Idempotency-Key", key));
    }
}
