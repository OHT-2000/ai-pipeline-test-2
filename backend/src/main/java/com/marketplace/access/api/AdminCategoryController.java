package com.marketplace.access.api;

import com.marketplace.access.application.AdminCategoryService;
import com.marketplace.access.application.CategoryView;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.CorrelationIdFilter;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin category endpoints from contracts/api-v1.md §4.
 */
@RestController
@RequestMapping("/api/v1/admin/categories")
public class AdminCategoryController {

    private final AdminCategoryService categories;
    private final ProblemDetailsFactory problems;

    public AdminCategoryController(AdminCategoryService categories, ProblemDetailsFactory problems) {
        this.categories = categories;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        List<CategoryView> result = categories.list();
        return ResponseEntity.ok(result);
    }

    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody AdminRequests.CategoryCreate body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<CategoryView> result = categories.create(actor, body.slug(), body.name(), body.sortOrder(),
                CorrelationIdFilter.current(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody AdminRequests.CategoryUpdate body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<CategoryView> result = categories.update(actor, id, body.name(), body.sortOrder(),
                body.active(), CorrelationIdFilter.current(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.ok(result.successValue().orElseThrow());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<Boolean> result = categories.delete(actor, id, CorrelationIdFilter.current(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
