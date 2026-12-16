package com.marketplace.trust.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trust.application.ReportListing;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reporting endpoint from contracts/api-v1.md §11 (FR-1001, RULE-1001).
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportListing reportListing;
    private final ProblemDetailsFactory problems;

    public ReportController(ReportListing reportListing, ProblemDetailsFactory problems) {
        this.reportListing = reportListing;
        this.problems = problems;
    }

    /**
     * Creates an open report for an active listing.
     *
     * @param actor authenticated reporter
     * @param body report request
     * @param request current request
     * @return 201 with the created report or a problem document
     */
    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) ModerationRequests.CreateReportRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<?> result = reportListing.execute(actor, body == null ? null : body.listingId(),
                body == null ? null : body.reasonCode(), body == null ? null : body.details());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }
}
