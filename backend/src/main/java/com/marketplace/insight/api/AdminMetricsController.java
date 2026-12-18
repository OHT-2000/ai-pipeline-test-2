package com.marketplace.insight.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.insight.application.QueryMetrics;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin business metrics endpoint from contracts/api-v1.md §13 (FR-1204, RULE-1203).
 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminMetricsController {

    private final QueryMetrics queryMetrics;
    private final ProblemDetailsFactory problems;

    public AdminMetricsController(QueryMetrics queryMetrics, ProblemDetailsFactory problems) {
        this.queryMetrics = queryMetrics;
        this.problems = problems;
    }

    @GetMapping("/metrics")
    public ResponseEntity<?> metrics(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(queryMetrics.execute(from, to), request, problems);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
