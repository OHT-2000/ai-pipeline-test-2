package com.marketplace.communication.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Buyer-seller inquiry thread (DB-017, RULE-901).
 *
 * <p>Participant projections deliberately carry only display name and city: inquiry payloads never
 * expose email or phone (RULE-902, RULE-905).
 */
public record Inquiry(UUID id, UUID listingId, String listingTitle, UUID buyerId, String buyerDisplayName,
        String buyerCity, UUID sellerId, String sellerDisplayName, String sellerCity, String status,
        Instant lastActivityAt, Instant createdAt, Instant closedAt) {

    public boolean isParticipant(UUID userId) {
        return isBuyer(userId) || isSeller(userId);
    }

    public boolean isBuyer(UUID userId) {
        return buyerId.equals(userId);
    }

    public boolean isSeller(UUID userId) {
        return sellerId.equals(userId);
    }

    public boolean isOpen() {
        return "OPEN".equals(status);
    }
}
