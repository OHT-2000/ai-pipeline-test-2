package com.marketplace.catalog.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for public listing comments (DB-029).
 */
public interface CommentRepository {

    /**
     * Finds the status of a listing so visibility can be enforced (RULE-1406).
     *
     * @param listingId listing id
     * @return the status when the listing exists
     */
    Optional<String> findListingStatus(UUID listingId);

    /**
     * Reads a page of visible comments newest first.
     *
     * @param listingId listing id
     * @param size page size
     * @param offset zero-based row offset
     * @return visible comments
     */
    List<ListingComment> findVisible(UUID listingId, int size, long offset);

    /**
     * Counts visible comments for a listing.
     *
     * @param listingId listing id
     * @return visible comment count
     */
    long countVisible(UUID listingId);

    /**
     * Loads one comment including soft-deleted rows.
     *
     * @param commentId comment id
     * @return the comment when it exists
     */
    Optional<ListingComment> findComment(UUID commentId);

    /**
     * Inserts a new comment.
     *
     * @param comment comment to persist
     */
    void insert(ListingComment comment);

    /**
     * Updates the body when the expected version still matches.
     *
     * @param commentId comment id
     * @param expectedVersion version supplied by the client
     * @param body new body
     * @param now edit instant
     * @return true when one visible row was updated
     */
    boolean updateBody(UUID commentId, int expectedVersion, String body, Instant now);

    /**
     * Soft-deletes a visible comment.
     *
     * @param commentId comment id
     * @param deletedBy acting user
     * @param now deletion instant
     * @return true when one visible row was deleted
     */
    boolean softDelete(UUID commentId, UUID deletedBy, Instant now);
}
