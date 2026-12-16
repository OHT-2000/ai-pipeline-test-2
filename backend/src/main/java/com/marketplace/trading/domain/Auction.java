package com.marketplace.trading.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Locked or read snapshot of an auction with its listing state (DB-012).
 *
 * @param listingId auction listing id
 * @param sellerId listing owner
 * @param listingStatus listing status
 * @param status auction status
 * @param startPrice starting price
 * @param reservePrice optional reserve, never exposed publicly
 * @param buyNowPrice optional buy-now price
 * @param minimumIncrement minimum bid increment
 * @param startsAt start instant
 * @param endsAt end instant
 * @param currentHighBidId id of the current high bid, null when there is none
 * @param currentHighAmountMinor amount of the current high bid, null when there is none
 * @param bidCount accepted bid count
 * @param version optimistic version
 */
public record Auction(UUID listingId, UUID sellerId, String listingStatus, String status, Money startPrice,
        Money reservePrice, Money buyNowPrice, Money minimumIncrement, Instant startsAt, Instant endsAt,
        UUID currentHighBidId, Long currentHighAmountMinor, int bidCount, int version) {

    public boolean isOpenAt(Instant now) {
        return "OPEN".equals(status) && !now.isBefore(startsAt) && now.isBefore(endsAt);
    }

    public Money currentHighBid() {
        return currentHighAmountMinor == null ? null : Money.eur(currentHighAmountMinor);
    }
}
