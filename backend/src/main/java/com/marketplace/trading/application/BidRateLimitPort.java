package com.marketplace.trading.application;

import java.util.OptionalInt;
import java.util.UUID;

/**
 * Fixed-window bid rate limit port (RULE-106: 30 bids per minute per user).
 */
public interface BidRateLimitPort {

    /**
     * Consumes one bid allowance for a user.
     *
     * @param userId authenticated bidder
     * @return empty when the bid may proceed, otherwise the retry delay in seconds
     */
    OptionalInt consume(UUID userId);
}
