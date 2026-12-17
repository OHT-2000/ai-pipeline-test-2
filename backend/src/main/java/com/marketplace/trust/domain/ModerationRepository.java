package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for reports, moderation actions and the cascades they trigger (DB-019, DB-020,
 * RULE-1002, RULE-1004, RULE-404).
 */
public interface ModerationRepository {

    Optional<ListingTarget> lockListing(UUID listingId);

    Optional<ListingTarget> findListing(UUID listingId);

    boolean hasOpenReport(UUID listingId, UUID reporterId);

    Optional<UUID> insertReport(UUID listingId, UUID reporterId, ReasonCode reasonCode, String details,
            Instant now);

    List<Report> findReports(String status, int size, int offset);

    long countReports(String status);

    Optional<Report> findReport(UUID reportId);

    Optional<Report> lockReport(UUID reportId);

    boolean resolveReport(UUID reportId, ReportStatus status, UUID resolvedBy, Instant now);

    long countReportsByReporterSince(UUID reporterId, Instant since);

    Optional<Instant> earliestReportSince(UUID reporterId, Instant since);

    boolean suspendListing(UUID listingId, String reasonCode, Instant now);

    boolean restoreListing(UUID listingId, String status, Instant now);

    boolean cancelAuction(UUID listingId, Instant now);

    boolean reopenAuction(UUID listingId, String status, Instant now);

    void markActiveBidsLost(UUID listingId);

    Optional<UserTarget> lockUser(UUID userId);

    boolean suspendUser(UUID userId, Instant now);

    boolean unsuspendUser(UUID userId, Instant now);

    List<UUID> activeListings(UUID sellerId);

    Optional<CommentTarget> findComment(UUID commentId);

    boolean softDeleteComment(UUID commentId, UUID deletedBy, Instant now);

    void insertAction(ModerationAction action);

    List<ModerationAction> findActions(ModerationTargetType targetType, UUID targetId, int size, int offset);

    long countActions(ModerationTargetType targetType, UUID targetId);
}
