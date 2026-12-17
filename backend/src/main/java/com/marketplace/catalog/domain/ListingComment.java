package com.marketplace.catalog.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One listing comment aggregate (DB-029, RULE-1401..RULE-1408).
 *
 * @param id comment id
 * @param listingId owning listing
 * @param authorId author account id, never exposed publicly
 * @param authorDisplayName author display name snapshot for public projection
 * @param body plain-text body
 * @param createdAt creation instant
 * @param editedAt last edit instant, null when never edited
 * @param version optimistic-locking version, incremented on edit
 * @param deletedAt soft-delete instant, null while visible
 * @param deletedBy actor who soft-deleted the row
 */
public record ListingComment(UUID id, UUID listingId, UUID authorId, String authorDisplayName, String body,
        Instant createdAt, Instant editedAt, int version, Instant deletedAt, UUID deletedBy) {

    /**
     * Whether the row has been soft-deleted.
     *
     * @return true when {@code deleted_at} is set
     */
    public boolean deleted() {
        return deletedAt != null;
    }
}
