package com.marketplace.selling.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;

/**
 * Validated auction terms supplied by the seller.
 *
 * @param startPrice starting price
 * @param reservePrice optional reserve
 * @param buyNowPrice optional buy-now price
 * @param minimumIncrement minimum increment
 * @param endsAt end instant
 */
public record AuctionTerms(Money startPrice, Money reservePrice, Money buyNowPrice, Money minimumIncrement,
        Instant endsAt) {
}
