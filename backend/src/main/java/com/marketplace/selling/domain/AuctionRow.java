package com.marketplace.selling.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Auction terms and state (DB-012).
 *
 * @param listingId listing id
 * @param startPrice starting price
 * @param reservePrice optional reserve
 * @param buyNowPrice optional buy-now price
 * @param minimumIncrement minimum bid increment
 * @param startsAt start instant
 * @param endsAt end instant
 * @param status auction status
 * @param currentHighBidId optional high bid id (owned by FEAT-007)
 * @param bidCount accepted bid count
 */
public record AuctionRow(UUID listingId, Money startPrice, Money reservePrice, Money buyNowPrice,
        Money minimumIncrement, Instant startsAt, Instant endsAt, String status, UUID currentHighBidId,
        int bidCount) {
}
