package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes problem+json from servlet filters without relying on Spring MVC advice.
 */
@Component
public class ProblemWriter {

    private final ProblemDetailsFactory problems;
    private final ObjectMapper objectMapper;

    public ProblemWriter(ProblemDetailsFactory problems, ObjectMapper objectMapper) {
        this.problems = problems;
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, DomainError error)
            throws IOException {
        ResponseEntity<ProblemDetail> entity = problems.response(error, request);
        response.setStatus(error.status());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        entity.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
        objectMapper.writeValue(response.getOutputStream(), entity.getBody());
    }
}
