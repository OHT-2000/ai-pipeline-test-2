package com.marketplace.platform.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.ObjectMapper;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.StreamUtils;

@Tag("feature-001")
@DisplayName("Edge case: oversized request bodies")
class PayloadSizeLimitFilterTest {

    private final ProblemDetailsFactory problems = new ProblemDetailsFactory();
    private final ObjectMapper objectMapper = tools.jackson.databind.json.JsonMapper.builder().build();

    @Test
    @DisplayName("AC-002 edge: a body above the limit returns 413 MARKETPLACE_PAYLOAD_TOO_LARGE")
    void oversizedBody_returns413() throws Exception {
        PayloadSizeLimitFilter filter = new PayloadSizeLimitFilter(10L, problems, objectMapper);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/test/validate");
        request.setContent(new byte[20]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertThat(chained).isFalse();
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString()).contains("MARKETPLACE_PAYLOAD_TOO_LARGE");
    }

    @Test
    @DisplayName("CR-008: a chunked body without Content-Length is limited while reading")
    void chunkedBody_returns413() throws Exception {
        PayloadSizeLimitFilter filter = new PayloadSizeLimitFilter(10L, problems, objectMapper);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/test/validate") {
            @Override
            public long getContentLengthLong() {
                return -1L;
            }
        };
        request.setContent(new byte[20]);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> StreamUtils.copyToByteArray(req.getInputStream()));

        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString()).contains("MARKETPLACE_PAYLOAD_TOO_LARGE");
    }

    @Test
    @DisplayName("AC-002 edge: a body within the limit reaches the handler")
    void bodyWithinLimit_reachesHandler() throws Exception {
        PayloadSizeLimitFilter filter = new PayloadSizeLimitFilter(1024L, problems, objectMapper);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/test/validate");
        request.setContent(new byte[10]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertThat(chained).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
