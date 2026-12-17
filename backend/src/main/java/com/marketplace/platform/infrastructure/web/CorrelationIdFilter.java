package com.marketplace.platform.infrastructure.web;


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
import org.springframework.web.servlet.HandlerMapping;

/**
 * Accepts or generates the request correlation id, echoes it and writes one structured request log
 * line with the route template, status and duration (FR-104, FR-1202, AC-133, AC-199).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String MDC_EVENT = "event";
    public static final String MDC_ROUTE = "route";
    public static final String MDC_METHOD = "method";
    public static final String MDC_STATUS = "status";
    public static final String MDC_DURATION_MS = "durationMs";

    private static final Logger LOG = LoggerFactory.getLogger(CorrelationIdFilter.class);
    private static final String ATTRIBUTE = CorrelationIdFilter.class.getName() + ".correlationId";
    private static final String UNMATCHED_ROUTE = "UNMATCHED";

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
            MDC.put(MDC_EVENT, "http_request");
            MDC.put(MDC_ROUTE, routeTemplate(request));
            MDC.put(MDC_METHOD, request.getMethod());
            MDC.put(MDC_STATUS, Integer.toString(response.getStatus()));
            MDC.put(MDC_DURATION_MS, Long.toString(durationMs));
            try {
                LOG.info("request completed");
            } finally {
                MDC.remove(MDC_EVENT);
                MDC.remove(MDC_ROUTE);
                MDC.remove(MDC_METHOD);
                MDC.remove(MDC_STATUS);
                MDC.remove(MDC_DURATION_MS);
                MDC.remove(MDC_KEY);
            }
        }
    }

    private static String routeTemplate(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern instanceof String value && !value.isBlank()) {
            return value;
        }
        return UNMATCHED_ROUTE;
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
