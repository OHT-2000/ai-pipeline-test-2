package com.marketplace.selling.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-user upload window (RULE-106: 30 uploads per hour).
 */
@Component
public class UploadRateLimiter {

    private static final long WINDOW_MILLIS = 3_600_000L;

    private final int uploadsPerHour;
    private final ClockPort clock;
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

    public UploadRateLimiter(@Value("${marketplace.media.uploads-per-hour:30}") int uploadsPerHour,
            ClockPort clock) {
        this.uploadsPerHour = uploadsPerHour;
        this.clock = clock;
    }

    /**
     * Consumes one upload slot.
     *
     * @param userId uploader
     * @return success or a rate-limit error carrying Retry-After seconds
     */
    public Result<Boolean> allow(UUID userId) {
        long now = clock.now().toEpochMilli();
        Window window = windows.compute(userId,
                (key, current) -> current == null || now - current.startedAt >= WINDOW_MILLIS
                        ? new Window(now) : current);
        if (window.count.incrementAndGet() > uploadsPerHour) {
            long retryAfter = Math.max(1L, (window.startedAt + WINDOW_MILLIS - now + 999L) / 1000L);
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_RATE_LIMITED,
                    "Too many image uploads", java.util.List.of(),
                    Map.of("retryAfterSeconds", retryAfter)));
        }
        return Result.ok(Boolean.TRUE);
    }

    private static final class Window {

        private final long startedAt;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}
