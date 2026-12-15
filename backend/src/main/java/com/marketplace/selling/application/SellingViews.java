package com.marketplace.selling.application;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response payloads for selling, media and category endpoints.
 */
public final class SellingViews {

    private SellingViews() {
    }

    public record CategoryView(UUID id, String slug, String name) {
    }

    public record ImageView(UUID id, UUID mediaId, String previewUrl, boolean primary, int width, int height) {
    }

    public record AuctionView(Money startPrice, Money reservePrice, Money buyNowPrice, Money minimumIncrement,
            Instant endsAt, String status, Money currentHighBid, int bidCount) {
    }

    public record ListingManageView(UUID id, String status, int version, String title, String description,
            CategoryView category, String condition, String saleMode, Money price, AuctionView auction,
            List<ImageView> images, Instant publishedAt, Instant archivedAt, String suspendedReasonCode,
            Instant createdAt, Instant updatedAt) {

        public ListingManageView {
            images = List.copyOf(images);
        }
    }

    public record MediaUploadView(UUID mediaId, String status, String storagePath, int width, int height,
            String contentType, long byteSize, String contentUrl) {
    }

    public record MediaContent(byte[] bytes, String contentType, boolean publicCache) {

        public MediaContent {
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }
}
