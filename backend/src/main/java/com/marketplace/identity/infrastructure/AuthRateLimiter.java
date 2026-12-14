package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.ClockPort;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fixed-window rate limiter for identity endpoints (RULE-106, AC-169).
 *
 * <p>The single-instance local POC keeps windows in memory. A multi-instance deployment
 * must replace this adapter with a shared store.
 */
@Component
public class AuthRateLimiter {

    private final boolean enabled;
    private final ClockPort clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public AuthRateLimiter(@Value("${marketplace.auth.rate-limit-enabled:true}") boolean enabled, ClockPort clock) {
        this.enabled = enabled;
        this.clock = clock;
    }

    /**
     * Counts a request and reports the retry delay when the limit is exceeded.
     *
     * @param key endpoint and principal key
     * @param limit maximum requests in the window
     * @param window window duration
     * @return retry-after seconds when limited, otherwise empty
     */
    public Optional<Long> check(String key, int limit, Duration window) {
        if (!enabled) {
            return Optional.empty();
        }
        long now = clock.now().toEpochMilli();
        Window current = windows.compute(key, (ignored, existing) ->
                existing == null || now - existing.startedAt >= window.toMillis()
                        ? new Window(now) : existing);
        if (current.count.incrementAndGet() > limit) {
            long retryAfter = Math.max(1L,
                    (current.startedAt + window.toMillis() - now + 999L) / 1000L);
            return Optional.of(retryAfter);
        }
        return Optional.empty();
    }

    private static final class Window {

        private final long startedAt;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}
