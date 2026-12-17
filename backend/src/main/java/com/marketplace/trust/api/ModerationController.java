package com.marketplace.trust.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.CorrelationIdFilter;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trust.application.DeleteComment;
import com.marketplace.trust.application.HideListing;
import com.marketplace.trust.application.ListModerationActions;
import com.marketplace.trust.application.ListReports;
import com.marketplace.trust.application.ResolveReport;
import com.marketplace.trust.application.RestoreListing;
import com.marketplace.trust.application.SuspendUser;
import com.marketplace.trust.application.UnsuspendUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Moderation endpoints from contracts/api-v1.md §11. Access is restricted to MODERATOR and ADMIN by the
 * security configuration; conflict-of-interest checks live in the use cases (RULE-1006).
 */
@RestController
@RequestMapping("/api/v1/moderation")
public class ModerationController {

    private final ListReports listReports;
    private final ResolveReport resolveReport;
    private final HideListing hideListing;
    private final RestoreListing restoreListing;
    private final SuspendUser suspendUser;
    private final UnsuspendUser unsuspendUser;
    private final ListModerationActions listModerationActions;
    private final DeleteComment deleteComment;
    private final ProblemDetailsFactory problems;

    public ModerationController(ListReports listReports, ResolveReport resolveReport,
            HideListing hideListing, RestoreListing restoreListing, SuspendUser suspendUser,
            UnsuspendUser unsuspendUser, ListModerationActions listModerationActions,
            DeleteComment deleteComment, ProblemDetailsFactory problems) {
        this.listReports = listReports;
        this.resolveReport = resolveReport;
        this.hideListing = hideListing;
        this.restoreListing = restoreListing;
        this.suspendUser = suspendUser;
        this.unsuspendUser = unsuspendUser;
        this.listModerationActions = listModerationActions;
        this.deleteComment = deleteComment;
        this.problems = problems;
    }

    @GetMapping("/reports")
    public ResponseEntity<?> reports(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listReports.execute(status, id, page, size), request, problems);
    }

    @PostMapping("/reports/{id}/resolve")
    public ResponseEntity<?> resolve(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.ResolveReportRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = resolveReport.execute(actor, id, body == null ? null : body.outcome(),
                body == null ? null : body.notes(), CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/listings/{id}/hide")
    public ResponseEntity<?> hide(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.HideListingRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = hideListing.execute(actor, id, body == null ? null : body.reasonCode(),
                body == null ? null : body.notes(), CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/listings/{id}/restore")
    public ResponseEntity<?> restore(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.RestoreListingRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = restoreListing.execute(actor, id, body == null ? null : body.notes(),
                CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/users/{id}/suspend")
    public ResponseEntity<?> suspend(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.SuspendUserRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = suspendUser.execute(actor, id, body == null ? null : body.reasonCode(),
                body == null ? null : body.notes(), CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/users/{id}/unsuspend")
    public ResponseEntity<?> unsuspend(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.UnsuspendUserRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = unsuspendUser.execute(actor, id, body == null ? null : body.notes(),
                CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/comments/{id}/delete")
    public ResponseEntity<?> deleteComment(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) ModerationRequests.DeleteCommentRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = deleteComment.execute(actor, id, body == null ? null : body.reasonCode(),
                body == null ? null : body.notes(), CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @GetMapping("/actions")
    public ResponseEntity<?> actions(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listModerationActions.execute(targetType, targetId, page, size),
                request, problems);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
