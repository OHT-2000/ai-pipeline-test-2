package com.marketplace.trust.application;

import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.Report;
import com.marketplace.trust.domain.ReportStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Moderation response payloads from contracts/api-v1.md §11. Only display names are exposed; no
 * email, phone or message body ever leaves this projection (FR-1009).
 */
public final class ModerationViews {

    private ModerationViews() {
    }

    public record ReportView(UUID id, String status, UUID listingId, String listingTitle, String listingStatus,
            UUID sellerId, String sellerDisplayName, String sellerStatus, UUID reporterId,
            String reporterDisplayName, String reasonCode, String details, Instant createdAt,
            Instant resolvedAt, String resolutionOutcome) {

        public static ReportView of(Report report) {
            String outcome = report.status() == ReportStatus.OPEN ? null : report.status().name();
            return new ReportView(report.id(), report.status().name(), report.listingId(),
                    report.listingTitle(), report.listingStatus(), report.sellerId(),
                    report.sellerDisplayName(), report.sellerStatus(), report.reporterId(),
                    report.reporterDisplayName(),
                    report.reasonCode().name(), report.details(), report.createdAt(), report.resolvedAt(),
                    outcome);
        }
    }

    public record ModerationActionView(UUID id, UUID actorId, String actorDisplayName, String action,
            String targetType, UUID targetId, String reasonCode, String notes, Instant createdAt) {

        public static ModerationActionView of(ModerationAction action) {
            return new ModerationActionView(action.id(), action.actorId(), action.actorDisplayName(),
                    action.action().name(), action.targetType().name(), action.targetId(),
                    action.reasonCode() == null ? null : action.reasonCode().name(), action.notes(),
                    action.createdAt());
        }
    }

    public record ReportCreatedView(UUID id, String status, Instant createdAt) {
    }

    public record ListingStatusView(UUID listingId, String status) {
    }

    public record UserStatusView(UUID userId, String status) {
    }

    public record CommentDeletedView(UUID commentId, Instant deletedAt) {
    }
}
