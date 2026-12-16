package com.marketplace.trading.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trading.application.TradingService;
import com.marketplace.trading.application.TradingViews;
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
 * Order and simulated payment endpoints from contracts/api-v1.md §9.
 */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final TradingService trading;
    private final ProblemDetailsFactory problems;

    public OrderController(TradingService trading, ProblemDetailsFactory problems) {
        this.trading = trading;
        this.problems = problems;
    }

    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) CreateOrderRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        UUID listingId = body == null ? null : body.listingId();
        var result = trading.create(actor, listingId);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(trading.list(actor, role, status, page, size), request, problems);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(trading.detail(actor, id), request, problems);
    }

    @PostMapping("/{id}/payment")
    public ResponseEntity<?> pay(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(trading.pay(actor, id), request, problems);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancel(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(trading.cancel(actor, id), request, problems);
    }

    @PostMapping("/{id}/confirm-receipt")
    public ResponseEntity<?> confirm(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(trading.confirm(actor, id), request, problems);
    }

    @PostMapping("/{id}/rating")
    public ResponseEntity<?> rate(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) RatingRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<TradingViews.RatingResponse> result = trading.rate(actor, id, body == null ? null : body.stars());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(com.marketplace.platform.domain.DomainError.of(
                ErrorCode.MARKETPLACE_UNAUTHENTICATED, "Access token is missing or invalid"), request);
    }

    /** Request body for buy-now order creation. */
    public record CreateOrderRequest(UUID listingId) {
    }

    /** Request body for a rating. */
    public record RatingRequest(Integer stars) {
    }
}
