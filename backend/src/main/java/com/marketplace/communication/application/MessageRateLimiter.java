package com.marketplace.communication.application;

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
 * Per-user, per-thread message window (RULE-106: 20 messages per hour per thread).
 */
@Component
public class MessageRateLimiter {

    private static final long WINDOW_MILLIS = 3_600_000L;

    private final int messagesPerHour;
    private final ClockPort clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public MessageRateLimiter(@Value("${marketplace.inquiries.messages-per-hour:20}") int messagesPerHour,
            ClockPort clock) {
        this.messagesPerHour = messagesPerHour;
        this.clock = clock;
    }

    /**
     * Consumes one message slot for a participant in a thread.
     *
     * @param threadId thread id
     * @param userId sender id
     * @return success or a rate-limit error carrying Retry-After seconds
     */
    public Result<Boolean> allow(UUID threadId, UUID userId) {
        long now = clock.now().toEpochMilli();
        String key = threadId + ":" + userId;
        Window window = windows.compute(key,
                (ignored, current) -> current == null || now - current.startedAt >= WINDOW_MILLIS
                        ? new Window(now) : current);
        if (window.count.incrementAndGet() > messagesPerHour) {
            long retryAfter = Math.max(1L, (window.startedAt + WINDOW_MILLIS - now + 999L) / 1000L);
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_RATE_LIMITED,
                    "Too many messages in this conversation", java.util.List.of(),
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
