package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import testonly.http.TestEndpointsConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-001")
@Import(TestEndpointsConfiguration.class)
@DisplayName("RULE-101: uniform problem+json error handling")
class ApiErrorHandlingTest extends AbstractIntegrationTest {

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
    @DisplayName("AC-002: an unknown path returns 404 problem+json without internals")
    void unknownPath_returns404ProblemDocument() {
        Response response = http.get("/api/v1/nope");

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.contentType()).startsWith("application/problem+json");
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(ErrorCode.fromCode(body.get("code").asText())).isPresent();
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(response.body()).doesNotContain("Exception", "java.", "select ", "at com.marketplace");
    }

    @Test
    @DisplayName("AC-002 edge: an unsupported method returns 405 MARKETPLACE_METHOD_NOT_ALLOWED")
    void unsupportedMethod_returns405() {
        Response response = http.exchange("DELETE", "/api/v1/health", Map.of(), null);

        assertThat(response.status()).isEqualTo(405);
        assertThat(response.contentType()).startsWith("application/problem+json");
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_METHOD_NOT_ALLOWED");
    }

    @Test
    @DisplayName("AC-003: an invalid body returns 400 MARKETPLACE_VALIDATION_FAILED with errors[]")
    void invalidBody_returns400WithFieldErrors() {
        Response response = postJson("/api/v1/test/validate", "{\"title\":\"\",\"quantity\":0}");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.contentType()).startsWith("application/problem+json");
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("title", "quantity");
    }

    @Test
    @DisplayName("AC-003 edge: malformed JSON returns 400 with a body error")
    void malformedJson_returns400ValidationFailed() {
        Response response = postJson("/api/v1/test/validate", "{");

        assertThat(response.status()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("body");
    }

    @Test
    @DisplayName("AC-004: a use case returning Result.Err maps to the declared status without throwing")
    void resultErr_mapsToDeclaredStatus() {
        Response response = http.get("/api/v1/test/result-err");

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.contentType()).startsWith("application/problem+json");
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(body.get("instance").asText()).isEqualTo(response.header("X-Correlation-Id"));
    }

    @Test
    @DisplayName("AC-008: an unhandled exception returns 500 with the correlation id and no internals")
    void unexpectedException_returns500WithoutInternals() {
        String correlationId = UUID.randomUUID().toString();
        Response response = http.get("/api/v1/test/boom", Map.of("X-Correlation-Id", correlationId));

        assertThat(response.status()).isEqualTo(500);
        assertThat(response.contentType()).startsWith("application/problem+json");
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_INTERNAL_ERROR");
        assertThat(body.get("instance").asText()).isEqualTo(correlationId);
        assertThat(response.body()).doesNotContain("secret internal detail", "IllegalStateException",
                "select * from app_user", "app_user");
    }

    @Test
    @DisplayName("CR-003: an unsupported Accept header returns 406 problem+json, not 500")
    void unsupportedAccept_returns406() {
        for (String accept : List.of("application/xml", "text/html")) {
            Response response = http.get("/api/v1/health", Map.of("Accept", accept));

            assertThat(response.status()).as("Accept %s", accept).isEqualTo(406);
            assertThat(response.contentType()).as("Accept %s", accept)
                    .startsWith("application/problem+json");
            JsonNode body = objectMapper.readTree(response.body());
            assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
            assertThat(fieldNames(body.get("errors"))).contains("Accept");
            assertThat(body.get("instance").asText()).isEqualTo(response.header("X-Correlation-Id"));
        }
    }

    @Test
    @DisplayName("CR-002: an unsupported Content-Type returns 400 problem+json with a body error")
    void unsupportedContentType_returns400() {
        Response response = http.post("/api/v1/test/validate", "title=x",
                Map.of("Content-Type", "text/plain"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.contentType()).startsWith("application/problem+json");
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("body");
    }

    @Test
    @DisplayName("CR-002: a missing request parameter returns 400 with a field error")
    void missingParameter_returns400() {
        Response response = http.get("/api/v1/test/param");

        assertThat(response.status()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("value");
    }

    @Test
    @DisplayName("CR-002: a parameter type mismatch returns 400 with a field error")
    void typeMismatch_returns400() {
        Response response = http.get("/api/v1/test/number?value=abc");

        assertThat(response.status()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("value");
    }

    @Test
    @DisplayName("CR-002: a query binding failure returns 400 with a field error")
    void bindingFailure_returns400() {
        Response response = http.get("/api/v1/test/bind?quantity=abc");

        assertThat(response.status()).isEqualTo(400);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("code").asText()).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(fieldNames(body.get("errors"))).contains("quantity");
    }

    @Test
    @DisplayName("Failure flow: a database outage on an API call returns 503 MARKETPLACE_DEPENDENCY_UNAVAILABLE")
    void dependencyFailure_returns503() {
        Response response = http.get("/api/v1/test/dependency");

        assertThat(response.status()).isEqualTo(503);
        assertThat(response.header("Retry-After")).isNotBlank();
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_DEPENDENCY_UNAVAILABLE");
    }

    private Response postJson(String path, String body) {
        return http.post(path, body, Map.of("Content-Type", "application/json"));
    }

    private static List<String> fieldNames(JsonNode errors) {
        assertThat(errors.isArray()).isTrue();
        return java.util.stream.StreamSupport.stream(errors.spliterator(), false)
                .map(error -> error.get("field").asText())
                .toList();
    }
}
