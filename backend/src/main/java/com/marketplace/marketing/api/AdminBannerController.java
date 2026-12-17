package com.marketplace.marketing.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.marketing.application.BannerCommand;
import com.marketplace.marketing.application.BannerService;
import com.marketplace.marketing.application.BannerViews;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin banner management endpoints (contracts/api-v1.md §12). Access is restricted to ADMIN by the
 * security configuration (RULE-1102).
 */
@RestController
@RequestMapping("/api/v1/admin/banners")
public class AdminBannerController {

    private final BannerService banners;
    private final ProblemDetailsFactory problems;

    public AdminBannerController(BannerService banners, ProblemDetailsFactory problems) {
        this.banners = banners;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(required = false) String active,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        return ResultHttpMapper.toResponse(banners.listAdmin(active, page, size), request, problems);
    }

    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) BannerRequests.BannerRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<BannerViews.AdminBannerView> result = banners.create(actor, command(body));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestParam(required = false) String version,
            @RequestBody(required = false) BannerRequests.BannerRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Integer queryVersion;
        try {
            queryVersion = version == null || version.isBlank() ? null : Integer.valueOf(version);
        } catch (NumberFormatException ex) {
            return problems.response(DomainError.validation("Request validation failed",
                    List.of(new FieldViolation("version", "Version must be an integer"))), request);
        }
        Result<BannerViews.AdminBannerView> result = banners.update(actor, id, queryVersion, command(body));
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable UUID id, HttpServletRequest request) {
        Result<Boolean> result = banners.delete(id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/stats")
    public ResponseEntity<?> stats(@PathVariable UUID id,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            HttpServletRequest request) {
        return ResultHttpMapper.toResponse(banners.stats(id, from, to), request, problems);
    }

    private static BannerCommand command(BannerRequests.BannerRequest body) {
        if (body == null) {
            return new BannerCommand(null, null, null, null, null, null, null, null, null, null, null);
        }
        return new BannerCommand(body.title(), body.mediaId(), body.altText(), body.targetUrl(), body.slot(),
                body.startsAt(), body.endsAt(), body.active(), body.priority(), body.maxClicks(),
                body.version());
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
