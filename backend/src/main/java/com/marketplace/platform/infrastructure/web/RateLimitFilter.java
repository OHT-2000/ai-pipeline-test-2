package com.marketplace.platform.infrastructure.web;

import tools.jackson.databind.ObjectMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Baseline fixed-window rate limiter (RULE-106).
 *
 * <p>Disabled by default; a feature enables it with {@code marketplace.rate-limit.enabled=true}.
 * This baseline applies one global per-client limit. Features that own a rate-limited endpoint must
 * add per-route and per-principal limits rather than relying on the global default. The in-memory
 * window is acceptable for the single-instance local POC.
 */
@Component
@ConditionalOnProperty(prefix = "marketplace.rate-limit", name = "enabled", havingValue = "true")
@Order(Ordered.HIGHEST_PRECEDENCE + 30)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MILLIS = 60_000L;

    private final int requestsPerMinute;
    private final ProblemDetailsFactory problems;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(@Value("${marketplace.rate-limit.requests-per-minute:120}") int requestsPerMinute,
            ProblemDetailsFactory problems, ObjectMapper objectMapper) {
        this(requestsPerMinute, problems, objectMapper, Clock.systemUTC());
    }

    RateLimitFilter(int requestsPerMinute, ProblemDetailsFactory problems, ObjectMapper objectMapper, Clock clock) {
        this.requestsPerMinute = requestsPerMinute;
        this.problems = problems;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long now = clock.millis();
        String client = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        Window window = windows.compute(client,
                (key, current) -> current == null || now - current.startedAt >= WINDOW_MILLIS
                        ? new Window(now) : current);
        if (window.count.incrementAndGet() > requestsPerMinute) {
            long retryAfterSeconds = Math.max(1L, (window.startedAt + WINDOW_MILLIS - now + 999L) / 1000L);
            DomainError error = DomainError.of(ErrorCode.MARKETPLACE_RATE_LIMITED, "Too many requests");
            ResponseEntity<ProblemDetail> entity = problems.response(error, request);
            response.setStatus(error.status());
            response.setContentType("application/problem+json");
            response.setHeader("Retry-After", Long.toString(retryAfterSeconds));
            objectMapper.writeValue(response.getOutputStream(), entity.getBody());
            return;
        }
        chain.doFilter(request, response);
    }

    private static final class Window {

        private final long startedAt;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long startedAt) {
            this.startedAt = startedAt;
        }
    }
}
