package com.marketplace.trading.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trading.application.BidViews;
import com.marketplace.trading.application.PlaceBid;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bid placement endpoint from contracts/api-v1.md §8.
 */
@RestController
@RequestMapping("/api/v1/listings")
public class BidController {

    private final PlaceBid placeBid;
    private final ProblemDetailsFactory problems;

    public BidController(PlaceBid placeBid, ProblemDetailsFactory problems) {
        this.placeBid = placeBid;
        this.problems = problems;
    }

    /**
     * Places a bid.
     *
     * @param actor authenticated bidder
     * @param id listing id
     * @param body bid amount
     * @param request current request
     * @return 201 with the accepted bid or a problem document
     */
    @PostMapping("/{id}/bids")
    public ResponseEntity<?> place(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) BidRequests.PlaceBidRequest body, HttpServletRequest request) {
        if (actor == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Long amountMinor = body == null || body.amount() == null ? null : body.amount().amountMinor();
        Result<BidViews.PlaceBidResponse> result = placeBid.place(actor, id, amountMinor);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }
}
