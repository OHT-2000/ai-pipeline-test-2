package com.marketplace.catalog.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Read projection for one public catalog listing.
 */
public record CatalogListing(UUID id, String title, String description, String condition, String saleMode,
        String status, Money price, Money currentPrice, Money startPrice, Money reservePrice,
        Money buyNowPrice, Money minimumIncrement, Instant endsAt, String auctionStatus, int bidCount,
        Money finalPrice,
        Instant publishedAt, UUID primaryMediaId, UUID sellerId, String sellerDisplayName, String sellerCity,
        String sellerEmail, String sellerPhone, String sellerStatus, boolean contactSharingEnabled,
        UUID categoryId, String categorySlug, String categoryName, Double ratingAverage, int ratingCount,
        int commentCount) {
}
