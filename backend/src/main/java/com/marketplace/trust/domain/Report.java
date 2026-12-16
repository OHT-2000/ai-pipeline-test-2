package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One report against a listing (DB-019).
 *
 * @param id report id
 * @param listingId reported listing
 * @param listingTitle reported listing title
 * @param listingStatus reported listing status
 * @param sellerId listing owner
 * @param sellerDisplayName listing owner display name
 * @param reporterId reporting user
 * @param reporterDisplayName reporting user display name
 * @param reasonCode reason code
 * @param details optional free-text details
 * @param status lifecycle status
 * @param resolutionNotes notes entered when resolving
 * @param resolvedBy resolving moderator
 * @param resolvedAt resolution instant
 * @param createdAt creation instant
 */
public record Report(UUID id, UUID listingId, String listingTitle, String listingStatus, UUID sellerId,
        String sellerDisplayName, UUID reporterId, String reporterDisplayName, ReasonCode reasonCode,
        String details, ReportStatus status, String resolutionNotes, UUID resolvedBy, Instant resolvedAt,
        Instant createdAt) {
}
