package com.marketplace.platform.infrastructure.web;

import tools.jackson.databind.ObjectMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects declared request bodies above the configured limit with a 413 problem document.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class PayloadSizeLimitFilter extends OncePerRequestFilter {

    private final long maxBodyBytes;
    private final ProblemDetailsFactory problems;
    private final ObjectMapper objectMapper;

    public PayloadSizeLimitFilter(@Value("${marketplace.http.max-body-bytes:10485760}") long maxBodyBytes,
            ProblemDetailsFactory problems, ObjectMapper objectMapper) {
        this.maxBodyBytes = maxBodyBytes;
        this.problems = problems;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > maxBodyBytes) {
            DomainError error = DomainError.of(ErrorCode.MARKETPLACE_PAYLOAD_TOO_LARGE,
                    "Request body exceeds the configured limit");
            ResponseEntity<ProblemDetail> entity = problems.response(error, request);
            response.setStatus(error.status());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), entity.getBody());
            return;
        }
        chain.doFilter(request, response);
    }
}
