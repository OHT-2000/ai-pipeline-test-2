package com.marketplace.trading.infrastructure;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.trading.application.BidRateLimitPort;
import java.time.Duration;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fixed-window bid rate limiter (RULE-106: 30 bids per minute per user, AC-180).
 *
 * <p>The single-instance local POC keeps windows in memory.
 */
@Component
public class BidRateLimiter implements BidRateLimitPort {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final boolean enabled;
    private final int bidsPerMinute;
    private final ClockPort clock;
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong checks = new AtomicLong();

    public BidRateLimiter(@Value("${marketplace.bidding.rate-limit-enabled:true}") boolean enabled,
            @Value("${marketplace.bidding.bids-per-minute:30}") int bidsPerMinute, ClockPort clock) {
        this.enabled = enabled;
        this.bidsPerMinute = Math.max(1, bidsPerMinute);
        this.clock = clock;
    }

    @Override
    public OptionalInt consume(UUID userId) {
        if (!enabled) {
            return OptionalInt.empty();
        }
        long now = clock.now().toEpochMilli();
        if ((checks.incrementAndGet() & 255L) == 0) {
            windows.entrySet().removeIf(entry -> entry.getValue().expiresAt <= now);
        }
        Window window = windows.compute(userId, (ignored, existing) ->
                existing == null || now >= existing.expiresAt
                        ? new Window(now + WINDOW.toMillis()) : existing);
        if (window.count.incrementAndGet() > bidsPerMinute) {
            long retryAfter = Math.max(1L, (window.expiresAt - now + 999L) / 1000L);
            return OptionalInt.of((int) retryAfter);
        }
        return OptionalInt.empty();
    }

    private static final class Window {

        private final long expiresAt;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long expiresAt) {
            this.expiresAt = expiresAt;
        }
    }
}
