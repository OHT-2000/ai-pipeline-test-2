package com.marketplace.access.api;

import com.marketplace.access.application.AdminUserService;
import com.marketplace.access.application.AdminUserView;
import com.marketplace.access.application.PageView;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.CorrelationIdFilter;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin user and role endpoints from contracts/api-v1.md §4.
 */
@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

    private final AdminUserService users;
    private final ProblemDetailsFactory problems;

    public AdminUserController(AdminUserService users, ProblemDetailsFactory problems) {
        this.users = users;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<PageView<AdminUserView>> result = users.list(query, role, status, page, size);
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @PostMapping("/{userId}/roles")
    public ResponseEntity<?> grant(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID userId,
            @RequestBody AdminRequests.RoleChange body, HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<AdminUserView> result = users.grant(actor, userId, body.role(),
                CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @DeleteMapping("/{userId}/roles/{role}")
    public ResponseEntity<?> revoke(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID userId,
            @PathVariable String role, HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<AdminUserView> result = users.revoke(actor, userId, role,
                CorrelationIdFilter.current(request));
        return ResultHttpMapper.toResponse(result, request, problems);
    }
}
