package com.marketplace.trading.domain;

import com.marketplace.platform.domain.Money;
import java.util.UUID;

/** Listing fields needed to create an order. */
public record ListingOrderInfo(UUID listingId, String title, UUID sellerId, String status, String saleMode,
        Money price, Money buyNowPrice) {
}
