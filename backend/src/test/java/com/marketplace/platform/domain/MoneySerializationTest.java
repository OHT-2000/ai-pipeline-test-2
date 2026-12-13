package com.marketplace.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.platform.infrastructure.jackson.MoneyJacksonModule;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-006: UTC timestamps and minor-unit money on the wire")
class MoneySerializationTest {

    private final ObjectMapper objectMapper = JsonMapper.builder()
            .addModule(new MoneyJacksonModule())
            .build();

    @Test
    @DisplayName("AC-006: Money serializes as amountMinor plus currency")
    void money_serializesAsMinorUnitsAndCurrency() throws Exception {
        String json = objectMapper.writeValueAsString(Money.eur(1999));

        assertThat(json).isEqualTo("{\"amountMinor\":1999,\"currency\":\"EUR\"}");
        assertThat(objectMapper.readValue(json, Money.class)).isEqualTo(Money.eur(1999));
    }

    @Test
    @DisplayName("AC-006: Instant serializes as UTC ISO-8601 with Z")
    void instant_serializesAsUtcWithZuluSuffix() throws Exception {
        String json = objectMapper.writeValueAsString(Instant.parse("2026-12-13T17:10:00Z"));

        assertThat(json).isEqualTo("\"2026-12-13T17:10:00Z\"");
        assertThat(json).endsWith("Z\"");
    }
}
