package com.marketplace.trading.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/** Read projection for an order. */
public record OrderRow(UUID id, UUID listingId, String listingTitle, UUID buyerId, String buyerName,
        UUID sellerId, String sellerName, String sellerEmail, String sellerPhone, String buyerEmail,
        String buyerPhone, String buyerStatus, String sellerStatus, String origin,
        String saleMode, Money itemPrice, Money fee, Money total, String status, Instant paymentDueAt,
        Instant paidAt, Instant completedAt, Instant createdAt, PaymentRow payment, RatingRow rating) {
}
