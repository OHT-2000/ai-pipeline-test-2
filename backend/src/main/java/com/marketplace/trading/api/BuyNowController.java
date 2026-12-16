package com.marketplace.trading.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trading.application.BuyNow;
import com.marketplace.trading.application.TradingViews;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Buy-now endpoint for auctions from contracts/api-v1.md §8.
 */
@RestController
@RequestMapping("/api/v1/listings")
public class BuyNowController {

    private final BuyNow buyNow;
    private final ProblemDetailsFactory problems;

    public BuyNowController(BuyNow buyNow, ProblemDetailsFactory problems) {
        this.buyNow = buyNow;
        this.problems = problems;
    }

    /**
     * Buys an auction listing at its buy-now price.
     *
     * @param actor authenticated buyer
     * @param id listing id
     * @param request current request
     * @return 201 with the order or a problem document
     */
    @PostMapping("/{id}/buy-now")
    public ResponseEntity<?> buy(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<TradingViews.OrderView> result = buyNow.buy(actor, id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }
}
