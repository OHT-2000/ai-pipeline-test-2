package com.marketplace.catalog.application;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Public catalog response payloads from contracts/api-v1.md §7.
 */
public final class CatalogViews {

    private CatalogViews() {
    }

    public record ContactView(String email, String phone) {
    }

    public record SellerView(UUID id, String displayName, String city, ContactView contact) {
    }

    public record CategoryView(UUID id, String slug, String name) {
    }

    public record RatingView(double average, int count) {
    }

    public record ImageView(UUID id, UUID mediaId, String previewUrl, boolean primary, int width, int height) {
    }

    public record AuctionView(Money startPrice, Money buyNowPrice, Money minimumIncrement,
            Instant endsAt, String status, Money currentHighBid, int bidCount) {
    }

    public record CardView(UUID id, String title, String primaryImageUrl, String saleMode, Money price,
            Money currentHighBid, int bidCount, Instant endsAt, Long timeRemainingSeconds, Instant postedAt,
            RatingView rating, int commentCount, boolean reserveMet, SellerView seller, CategoryView category) {
    }

    public record DetailView(UUID id, String title, String description, String condition, String status,
            String saleMode, Money price, Money currentHighBid, int bidCount, Instant endsAt,
            Long timeRemainingSeconds, Instant postedAt, RatingView rating, int commentCount,
            boolean reserveMet, SellerView seller, CategoryView category, List<ImageView> images,
            AuctionView auction, List<CommentViews.CommentView> comments, boolean canBid,
            boolean canBuyNow) {

        public DetailView {
            images = List.copyOf(images);
            comments = List.copyOf(comments);
        }
    }
}
