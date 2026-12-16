package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Locked moderation view of a listing and its optional auction.
 *
 * @param id listing id
 * @param sellerId listing owner
 * @param status listing status
 * @param suspendedReasonCode stored suspension reason, null when not suspended
 * @param soldAt sale instant
 * @param expiredAt expiry instant
 * @param auctionStatus auction status, null when the listing has no auction
 * @param auctionStartsAt auction start
 * @param auctionEndsAt auction end
 */
public record ListingTarget(UUID id, UUID sellerId, String status, String suspendedReasonCode, Instant soldAt,
        Instant expiredAt, String auctionStatus, Instant auctionStartsAt, Instant auctionEndsAt) {

    public boolean hasAuction() {
        return auctionStatus != null;
    }

    public boolean auctionWindowOpenAt(Instant now) {
        return auctionEndsAt != null && now.isBefore(auctionEndsAt);
    }

    public String reopenedAuctionStatusAt(Instant now) {
        if (auctionStartsAt != null && now.isBefore(auctionStartsAt)) {
            return "SCHEDULED";
        }
        return auctionWindowOpenAt(now) ? "OPEN" : "CANCELLED";
    }
}
