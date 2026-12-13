package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.web.server.LocalServerPort;

@Tag("feature-001")
@DisplayName("AC-199: correlation id echo, generation and logging")
class CorrelationIdTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    private HttpTestClient http;

    @BeforeEach
    void setUp() {
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("AC-199: a valid UUID header is echoed and appears in every request log line")
    void validCorrelationId_isEchoedAndLogged() {
        String supplied = UUID.randomUUID().toString();
        ListAppender<ILoggingEvent> appender = attachAppender();
        try {
            Response response = getHealth(supplied);

            assertThat(response.header("X-Correlation-Id")).isEqualTo(supplied);
            List<ILoggingEvent> requestEvents = appender.list.stream()
                    .filter(event -> event.getMDCPropertyMap().containsKey("correlationId"))
                    .toList();
            assertThat(requestEvents).isNotEmpty();
            assertThat(requestEvents).allSatisfy(event ->
                    assertThat(event.getMDCPropertyMap().get("correlationId")).isEqualTo(supplied));
        } finally {
            detachAppender(appender);
        }
    }

    @Test
    @DisplayName("AC-199: a missing header generates a UUID")
    void missingCorrelationId_generatesUuid() {
        Response response = http.get("/api/v1/health");

        String generated = response.header("X-Correlation-Id");
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
    }

    @Test
    @DisplayName("AC-199: an invalid header is replaced by a generated UUID")
    void invalidCorrelationId_isReplaced() {
        Response response = getHealth("not-a-uuid");

        String generated = response.header("X-Correlation-Id");
        assertThat(generated).isNotEqualTo("not-a-uuid");
        assertThat(UUID.fromString(generated).toString()).isEqualTo(generated);
    }

    private Response getHealth(String correlationId) {
        return http.get("/api/v1/health", Map.of("X-Correlation-Id", correlationId));
    }

    private static ListAppender<ILoggingEvent> attachAppender() {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.list = Collections.synchronizedList(new ArrayList<>());
        appender.start();
        root.addAppender(appender);
        return appender;
    }

    private static void detachAppender(ListAppender<ILoggingEvent> appender) {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        root.detachAppender(appender);
        appender.stop();
    }
}
