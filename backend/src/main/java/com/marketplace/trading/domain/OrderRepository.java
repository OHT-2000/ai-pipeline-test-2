package com.marketplace.trading.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence port for orders, payments, ledger and ratings. */
public interface OrderRepository {

    Optional<ListingOrderInfo> findListing(UUID listingId);

    Optional<OrderRow> findOrder(UUID orderId);

    List<OrderRow> listOrders(UUID userId, boolean seller, String status, int size, int offset);

    long countOrders(UUID userId, boolean seller, String status);

    boolean hasActiveOrder(UUID listingId);

    void insertOrder(UUID id, UUID listingId, UUID buyerId, UUID sellerId, String origin, String saleMode,
            long itemPriceMinor, long feeMinor, long totalMinor, Instant paymentDueAt, Instant createdAt);

    boolean updateStatus(UUID orderId, String expectedStatus, String newStatus, Instant paidAt,
            Instant completedAt, Instant cancelledAt, String cancelReason);

    boolean markListingSold(UUID listingId, Instant soldAt);

    void deleteOrder(UUID orderId);

    void restoreListing(UUID listingId, boolean auction, Instant now);

    void insertPayment(UUID orderId, String providerRef, long amountMinor, Instant capturedAt);

    void insertLedger(UUID orderId, String account, String direction, long amountMinor);

    Optional<RatingRow> findRating(UUID orderId);

    void insertRating(UUID orderId, UUID listingId, UUID buyerId, int stars, Instant createdAt);

    List<UUID> findExpiredOrderIds(Instant now, int limit);

    List<UUID> findCompletableOrderIds(Instant cutoff, int limit);

    double ratingAverage(UUID listingId);

    int ratingCount(UUID listingId);
}
