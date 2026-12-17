package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Minimal comment projection used by moderation deletion (DB-029, RULE-1404).
 *
 * @param id comment id
 * @param listingId owning listing
 * @param authorId author account id
 * @param deletedAt soft-delete instant, null while visible
 */
public record CommentTarget(UUID id, UUID listingId, UUID authorId, Instant deletedAt) {
}
