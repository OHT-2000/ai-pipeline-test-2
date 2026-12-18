package com.marketplace.privacy.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.privacy.application.ListPrivacyRequests;
import com.marketplace.privacy.application.UpdatePrivacyRequestStatus;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin privacy endpoints from contracts/api-v1.md §14 (FR-1310, FR-1312, AC-162, AC-195, AC-230).
 */
@RestController
@RequestMapping("/api/v1/admin/privacy")
public class AdminPrivacyController {

    private final ListPrivacyRequests listRequests;
    private final UpdatePrivacyRequestStatus updateStatus;
    private final ProblemDetailsFactory problems;

    public AdminPrivacyController(ListPrivacyRequests listRequests, UpdatePrivacyRequestStatus updateStatus,
            ProblemDetailsFactory problems) {
        this.listRequests = listRequests;
        this.updateStatus = updateStatus;
        this.problems = problems;
    }

    /**
     * Lists request metadata for administrators.
     *
     * @param actor authenticated administrator
     * @param type optional request type
     * @param status optional request status
     * @param page optional zero-based page
     * @param size optional page size
     * @param request current request
     * @return paged metadata without export contents
     */
    @GetMapping("/requests")
    public ResponseEntity<?> requests(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listRequests.execute(type, status, page, size), request, problems);
    }

    /**
     * Moves one REQUESTED request to COMPLETED or CANCELLED (AC-230).
     *
     * @param actor authenticated administrator
     * @param requestId request id
     * @param body target status
     * @param request current request
     * @return updated metadata
     */
    @PatchMapping("/requests/{requestId}")
    public ResponseEntity<?> update(@AuthenticationPrincipal CurrentUser actor,
            @PathVariable UUID requestId,
            @RequestBody(required = false) PrivacyRequests.StatusUpdate body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(
                updateStatus.execute(actor, requestId, body == null ? null : body.status()), request, problems);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
