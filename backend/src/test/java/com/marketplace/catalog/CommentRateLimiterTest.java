package com.marketplace.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.catalog.application.CommentRateLimiter;
import com.marketplace.platform.domain.ClockPort;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-014")
@DisplayName("RULE-1407: comment rate limit")
class CommentRateLimiterTest {

    @Test
    @DisplayName("RULE-1407: at most 20 comments per rolling hour")
    void rollingHourWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-17T10:00:00Z"));
        CommentRateLimiter limiter = new CommentRateLimiter(20, clock);
        UUID user = UUID.randomUUID();

        for (int i = 0; i < 20; i++) {
            assertThat(limiter.allow(user).isOk()).as("comment %s", i + 1).isTrue();
        }
        assertThat(limiter.allow(user).isOk()).isFalse();

        clock.advance(Duration.ofMinutes(30));
        assertThat(limiter.allow(user).isOk()).as("still 20 comments in the last hour").isFalse();

        clock.advance(Duration.ofMinutes(31));
        assertThat(limiter.allow(user).isOk()).as("old comments left the rolling window").isTrue();
    }

    private static final class MutableClock implements ClockPort {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public Instant now() {
            return now;
        }

        private void advance(Duration duration) {
            now = now.plus(duration);
        }
    }
}
