package com.marketplace.trust.api;

import java.util.UUID;

/**
 * Request bodies for the moderation endpoints (contracts/api-v1.md §11).
 */
public final class ModerationRequests {

    private ModerationRequests() {
    }

    public record CreateReportRequest(UUID listingId, String reasonCode, String details) {
    }

    public record ResolveReportRequest(String outcome, String notes) {
    }

    public record HideListingRequest(String reasonCode, String notes) {
    }

    public record RestoreListingRequest(String notes) {
    }

    public record SuspendUserRequest(String reasonCode, String notes) {
    }

    public record UnsuspendUserRequest(String notes) {
    }

    public record DeleteCommentRequest(String reasonCode, String notes) {
    }
}
