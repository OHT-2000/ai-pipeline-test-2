package com.marketplace.trading.application;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/** Order and rating response payloads from contracts/api-v1.md §9. */
public final class TradingViews {

    private TradingViews() {
    }

    public record PartyView(UUID id, String displayName) {
    }

    public record ContactView(String email, String phone) {
    }

    public record PaymentView(String provider, String status, Instant capturedAt) {
    }

    public record RatingView(int stars, Instant createdAt) {
    }

    public record OrderView(UUID id, String status, String origin, UUID listingId, String listingTitle,
            PartyView buyer, PartyView seller, Money itemPrice, Money fee, Money total,
            Instant paymentDueAt, Instant paidAt, Instant completedAt, Instant createdAt,
            ContactView counterpartyContact, PaymentView payment, boolean canRate, RatingView rating) {
    }

    public record OrderSummary(UUID id, String status, String origin, UUID listingId, String listingTitle,
            Money itemPrice, Money fee, Money total, Instant paymentDueAt, Instant createdAt,
            PartyView counterparty) {
    }

    public record RatingResponse(UUID orderId, UUID listingId, int stars, Instant createdAt) {
    }
}
