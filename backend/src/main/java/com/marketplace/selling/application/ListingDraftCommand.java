package com.marketplace.selling.application;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Seller-supplied draft fields.
 *
 * @param title title
 * @param description plain-text description
 * @param categoryId category id
 * @param condition condition enum name
 * @param saleMode sale mode enum name
 * @param price fixed price, fixed-price listings only
 * @param auction auction terms, auction listings only
 */
public record ListingDraftCommand(String title, String description, UUID categoryId, String condition,
        String saleMode, Money price, AuctionInput auction) {

    /**
     * Auction terms supplied by the seller.
     *
     * @param startPrice starting price
     * @param reservePrice optional reserve
     * @param buyNowPrice optional buy-now price
     * @param minimumIncrement minimum increment
     * @param endsAt end instant
     */
    public record AuctionInput(Money startPrice, Money reservePrice, Money buyNowPrice, Money minimumIncrement,
            Instant endsAt) {
    }
}
