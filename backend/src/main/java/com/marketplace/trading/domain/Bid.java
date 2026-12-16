package com.marketplace.trading.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * One accepted bid (DB-013). Amount and identity are immutable.
 *
 * @param id bid id
 * @param listingId auction listing id
 * @param bidderId bidder account id, never exposed publicly
 * @param bidderDisplayName bidder display name used for masking
 * @param amount bid amount
 * @param status ACTIVE, OUTBID, WON or LOST
 * @param placedAt placement instant
 */
public record Bid(UUID id, UUID listingId, UUID bidderId, String bidderDisplayName, Money amount, String status,
        Instant placedAt) {
}
