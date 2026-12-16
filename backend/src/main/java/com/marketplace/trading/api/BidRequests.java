package com.marketplace.trading.api;

import com.marketplace.platform.domain.Money;

/**
 * Bidding request payloads from contracts/api-v1.md §8.
 */
public final class BidRequests {

    private BidRequests() {
    }

    /**
     * Place-bid body.
     *
     * @param amount bid amount in minor units
     */
    public record PlaceBidRequest(Money amount) {
    }
}
