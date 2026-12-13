package com.marketplace.platform.api;

import com.marketplace.platform.application.HealthReport;
import com.marketplace.platform.application.HealthService;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous minimal health endpoint (FR-102, AC-001).
 */
@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final HealthService healthService;
    private final ProblemDetailsFactory problems;
    private final String version;

    public HealthController(HealthService healthService, ProblemDetailsFactory problems,
            @Value("${marketplace.version:${spring.application.version:dev}}") String version) {
        this.healthService = healthService;
        this.problems = problems;
        this.version = version;
    }

    /**
     * Reports service and database health.
     *
     * @param request current request, used for the correlation id
     * @return 200 health view when up; 503 problem document when a dependency is down
     */
    @GetMapping("/health")
    public ResponseEntity<?> health(HttpServletRequest request) {
        HealthReport report = healthService.check();
        if (report.isUp()) {
            return ResponseEntity.ok(new HealthView(report.status(), report.db(), version));
        }

        DomainError error = DomainError.of(ErrorCode.MARKETPLACE_DEPENDENCY_UNAVAILABLE,
                "A required dependency is unavailable");
        ResponseEntity<ProblemDetail> problem = problems.response(error, request);
        ProblemDetail body = problem.getBody();
        body.setProperty("db", report.db());
        body.setProperty("serviceStatus", report.status());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .headers(problem.getHeaders())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }
}
