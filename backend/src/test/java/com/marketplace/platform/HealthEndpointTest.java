package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-001")
@DisplayName("AC-001: anonymous health endpoint")
class HealthEndpointTest extends AbstractIntegrationTest {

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
    @DisplayName("AC-001: health returns 200 UP when the database is reachable")
    void health_databaseUp_returns200() {
        Response response = http.get("/api/v1/health");

        assertThat(response.status()).isEqualTo(200);
        JsonNode body = objectMapper.readTree(response.body());
        assertThat(body.get("status").asText()).isEqualTo("UP");
        assertThat(body.get("db").asText()).isEqualTo("UP");
        assertThat(body.get("version").asText()).isNotBlank();
        assertThat(response.header("X-Correlation-Id")).isNotBlank();
    }

    @Test
    @DisplayName("AC-001: the health endpoint is anonymous and cheap")
    void health_requiresNoAuthentication() {
        Response response = http.get("/api/v1/health");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("WWW-Authenticate")).isNull();
    }
}
