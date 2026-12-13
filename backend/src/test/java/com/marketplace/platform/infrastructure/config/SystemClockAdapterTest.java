package com.marketplace.platform.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("RULE-103: UTC clock port")
class SystemClockAdapterTest {

    @Test
    @DisplayName("RULE-103: the adapter returns the current UTC instant")
    void now_returnsCurrentUtcInstant() {
        Instant before = Instant.now();

        Instant now = new SystemClockAdapter().now();

        assertThat(Duration.between(before, now).abs()).isLessThan(Duration.ofSeconds(5));
    }
}
