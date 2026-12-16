package com.marketplace.trading.application;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Bidding response payloads from contracts/api-v1.md §8 and §16.
 */
public final class BidViews {

    private BidViews() {
    }

    public record BidView(UUID id, Money amount, String status, Instant placedAt) {
    }

    public record PublicBidView(Money amount, Instant placedAt, String bidderDisplayName) {
    }

    public record PlaceBidResponse(BidView bid, Money currentHighBid, int bidCount, Money minimumNextBid) {
    }

    public record AuctionStateView(UUID listingId, String auctionStatus, String listingStatus,
            Money startPrice, Money buyNowPrice, Money minimumIncrement, Money currentHighBid,
            Money minimumNextBid, int bidCount, boolean reserveMet, Instant endsAt, long timeRemainingSeconds) {
    }

    public record BidEventPayload(UUID listingId, Money currentHighBid, int bidCount, Money minimumNextBid,
            String bidderDisplayName, Instant placedAt) {
    }

    public record ClosedEventPayload(UUID listingId, String auctionStatus, String listingStatus,
            Money finalPrice) {
    }
}
