package com.marketplace.selling.api;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Request payloads for listing, media and category endpoints.
 */
public final class SellingRequests {

    private SellingRequests() {
    }

    public record ListingDraftRequest(String title, String description, UUID categoryId, String condition,
            String saleMode, Money price, AuctionRequest auction) {
    }

    public record AuctionRequest(Money startPrice, Money reservePrice, Money buyNowPrice,
            Money minimumIncrement, Instant endsAt) {
    }

    public record VersionRequest(int version) {
    }

    public record AttachImageRequest(UUID mediaId, Boolean primary) {
    }

    public record ReorderImageRequest(int position) {
    }
}
