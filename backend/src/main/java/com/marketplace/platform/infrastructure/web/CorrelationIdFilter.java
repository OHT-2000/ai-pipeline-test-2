package com.marketplace.platform.infrastructure.web;

import static net.logstash.logback.argument.StructuredArguments.kv;

import com.marketplace.platform.domain.CorrelationId;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts or generates the request correlation id, echoes it and binds it to the logging context
 * (FR-104, AC-199).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private static final Logger LOG = LoggerFactory.getLogger(CorrelationIdFilter.class);
    private static final String ATTRIBUTE = CorrelationIdFilter.class.getName() + ".correlationId";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CorrelationId correlationId = CorrelationId.fromHeader(request.getHeader(HEADER_NAME));
        request.setAttribute(ATTRIBUTE, correlationId.value());
        response.setHeader(HEADER_NAME, correlationId.value());
        MDC.put(MDC_KEY, correlationId.value());
        long startedAt = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - startedAt) / 1_000_000L;
            LOG.info("request completed",
                    kv("event", "http_request"),
                    kv("route", request.getRequestURI()),
                    kv("status", response.getStatus()),
                    kv("durationMs", durationMs));
            MDC.remove(MDC_KEY);
        }
    }

    /**
     * Returns the correlation id bound to this request.
     *
     * @param request current request
     * @return the correlation id, or a fresh one when the filter has not run
     */
    public static String current(HttpServletRequest request) {
        Object value = request.getAttribute(ATTRIBUTE);
        return value instanceof String id ? id : CorrelationId.generate().value();
    }
}
