package com.marketplace.selling.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * Persisted listing aggregate without child collections.
 *
 * @param id listing id
 * @param sellerId owner id
 * @param categoryId category id
 * @param categorySlug category slug
 * @param categoryName category display name
 * @param title title
 * @param description description
 * @param condition condition enum name
 * @param saleMode sale mode enum name
 * @param status status enum name
 * @param price fixed price, null for auctions
 * @param version optimistic version
 * @param publishedAt publication instant
 * @param archivedAt archive instant
 * @param suspendedReasonCode moderation reason
 * @param createdAt creation instant
 * @param updatedAt last update instant
 */
public record ListingRow(UUID id, UUID sellerId, UUID categoryId, String categorySlug, String categoryName,
        String title, String description, String condition, String saleMode, String status, Money price,
        int version, Instant publishedAt, Instant archivedAt, String suspendedReasonCode, Instant createdAt,
        Instant updatedAt) {
}
