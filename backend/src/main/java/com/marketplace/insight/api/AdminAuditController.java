package com.marketplace.insight.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.insight.application.QueryAudit;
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
 * Read-only admin audit endpoint from contracts/api-v1.md §13 (FR-1205, RULE-1203).
 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminAuditController {

    private final QueryAudit queryAudit;
    private final ProblemDetailsFactory problems;

    public AdminAuditController(QueryAudit queryAudit, ProblemDetailsFactory problems) {
        this.queryAudit = queryAudit;
        this.problems = problems;
    }

    @GetMapping("/audit")
    public ResponseEntity<?> audit(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(
                queryAudit.execute(targetType, targetId, actorId, page, size), request, problems);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
