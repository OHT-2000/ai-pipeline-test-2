package com.marketplace.catalog.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-user comment window (RULE-106, RULE-1407: 20 comments per hour).
 */
@Component
public class CommentRateLimiter {

    private static final long WINDOW_MILLIS = 3_600_000L;

    private final int commentsPerHour;
    private final ClockPort clock;
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

    public CommentRateLimiter(@Value("${marketplace.comments.per-hour:20}") int commentsPerHour,
            ClockPort clock) {
        this.commentsPerHour = commentsPerHour;
        this.clock = clock;
    }

    /**
     * Consumes one comment slot for a user.
     *
     * @param userId author id
     * @return success or a rate-limit error carrying Retry-After seconds
     */
    public Result<Boolean> allow(UUID userId) {
        long now = clock.now().toEpochMilli();
        Window window = windows.computeIfAbsent(userId, ignored -> new Window());
        synchronized (window) {
            window.removeOlderThan(now - WINDOW_MILLIS);
            if (window.timestamps.size() >= commentsPerHour) {
                long oldest = window.timestamps.peekFirst();
                long retryAfter = Math.max(1L, (oldest + WINDOW_MILLIS - now + 999L) / 1000L);
                return Result.err(new DomainError(ErrorCode.MARKETPLACE_RATE_LIMITED,
                        "Too many comments. Try again later", java.util.List.of(),
                        Map.of("retryAfterSeconds", retryAfter)));
            }
            window.timestamps.addLast(now);
            return Result.ok(Boolean.TRUE);
        }
    }

    private static final class Window {

        private final ArrayDeque<Long> timestamps = new ArrayDeque<>();

        private void removeOlderThan(long cutoff) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.removeFirst();
            }
        }
    }
}
