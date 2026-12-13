package com.marketplace.platform.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("feature-001")
@DisplayName("RULE-106: rate limit filter")
class RateLimitFilterTest {

    private final ProblemDetailsFactory problems = new ProblemDetailsFactory();
    private final ObjectMapper objectMapper = tools.jackson.databind.json.JsonMapper.builder().build();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-13T17:10:00Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("RULE-106: requests above the window limit return 429 with Retry-After")
    void requestsAboveLimit_return429() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(1, problems, objectMapper, clock);
        AtomicInteger chained = new AtomicInteger();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/health");
        request.setRemoteAddr("198.51.100.10");

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(request, first, (req, res) -> chained.incrementAndGet());

        MockHttpServletResponse second = new MockHttpServletResponse();
        filter.doFilter(request, second, (req, res) -> chained.incrementAndGet());

        assertThat(chained).hasValue(1);
        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(429);
        assertThat(second.getHeader("Retry-After")).isNotBlank();
        assertThat(second.getContentAsString()).contains("MARKETPLACE_RATE_LIMITED");
    }
}
