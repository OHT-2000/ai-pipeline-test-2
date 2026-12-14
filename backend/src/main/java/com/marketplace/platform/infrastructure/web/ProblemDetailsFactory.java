package com.marketplace.platform.infrastructure.web;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.FieldViolation;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Renders domain errors as RFC 7807 problem documents (RULE-101, ADR-003).
 */
@Component
public class ProblemDetailsFactory {

    public ResponseEntity<ProblemDetail> response(DomainError error, HttpServletRequest request) {
        return response(error, CorrelationIdFilter.current(request));
    }

    public ResponseEntity<ProblemDetail> response(DomainError error, String correlationId) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.valueOf(error.status()))
                .contentType(MediaType.APPLICATION_PROBLEM_JSON);
        if (error.status() == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            builder.header(HttpHeaders.RETRY_AFTER, "5");
        } else if (error.status() == HttpStatus.TOO_MANY_REQUESTS.value()
                && error.meta().containsKey("retryAfterSeconds")) {
            builder.header(HttpHeaders.RETRY_AFTER, String.valueOf(error.meta().get("retryAfterSeconds")));
        }
        return builder.body(document(error, correlationId));
    }

    public ProblemDetail document(DomainError error, String correlationId) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.valueOf(error.status()), error.message());
        problem.setTitle(error.code().title());
        problem.setInstance(URI.create(correlationId));
        problem.setProperty("code", error.code().name());
        problem.setProperty("errors", violations(error.violations()));
        if (!error.meta().isEmpty()) {
            problem.setProperty("meta", error.meta());
        }
        return problem;
    }

    private static List<Map<String, String>> violations(List<FieldViolation> violations) {
        return violations.stream()
                .map(violation -> Map.of("field", violation.field(), "message", violation.message()))
                .toList();
    }
}
