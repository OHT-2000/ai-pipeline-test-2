package com.marketplace.selling;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.Result;
import com.marketplace.selling.application.UploadRateLimiter;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-005")
@DisplayName("FEAT-005: upload rate limit")
class UploadRateLimiterTest {

    @Test
    @DisplayName("AC-178: a user may upload 30 times per rolling hour and then receives Retry-After")
    void uploads_areLimitedPerUserWindow() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T10:00:00Z"));
        ClockPort clock = now::get;
        UploadRateLimiter limiter = new UploadRateLimiter(30, clock);
        UUID seller = UUID.randomUUID();

        for (int i = 0; i < 30; i++) {
            assertThat(limiter.allow(seller).isOk()).isTrue();
        }
        Result<Boolean> rejected = limiter.allow(seller);
        assertThat(rejected.isOk()).isFalse();
        assertThat(rejected.failure().orElseThrow().code().name()).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(rejected.failure().orElseThrow().meta()).containsKey("retryAfterSeconds");
        assertThat(limiter.allow(UUID.randomUUID()).isOk()).isTrue();

        now.set(now.get().plus(Duration.ofHours(1)));
        assertThat(limiter.allow(seller).isOk()).isTrue();
    }
}
