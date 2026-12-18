package com.marketplace.privacy.api;

import com.marketplace.privacy.domain.PrivacyRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response DTOs for the privacy endpoints from contracts/api-v1.md §14.
 */
public final class PrivacyViews {

    private PrivacyViews() {
    }

    /**
     * Export acceptance response.
     *
     * @param requestId request id
     * @param status resulting request status
     */
    public record ExportRequest(UUID requestId, String status) {
    }

    /**
     * Erasure acceptance response.
     *
     * @param requestId request id
     * @param status resulting request status
     * @param graceEndsAt end of the 30-day grace period
     * @param deferralReason why anonymization is deferred, or null
     * @param deferredUntil latest deferral instant, or null
     */
    public record ErasureRequest(UUID requestId, String status, Instant graceEndsAt,
            String deferralReason, Instant deferredUntil) {
    }

    /**
     * Owner-visible request metadata; never includes archive contents.
     *
     * @param requestId request id
     * @param type request type
     * @param status lifecycle state
     * @param requestedAt request timestamp
     * @param completedAt completion timestamp, or null
     * @param cancelledAt cancellation timestamp, or null
     * @param graceEndsAt erasure grace expiry, or null
     * @param deferralReason deferral reason, or null
     * @param deferredUntil latest deferral instant, or null
     * @param downloadExpiresAt download expiry, or null
     * @param downloadAvailable whether the archive can be downloaded now
     * @param downloadExpired whether the archive link has expired
     */
    public record Request(UUID requestId, String type, String status, Instant requestedAt,
            Instant completedAt, Instant cancelledAt, Instant graceEndsAt, String deferralReason,
            Instant deferredUntil, Instant downloadExpiresAt, boolean downloadAvailable,
            boolean downloadExpired) {

        /**
         * Projects a stored request for its owner.
         *
         * @param request stored request
         * @param now current instant
         * @return owner-safe view
         */
        public static Request from(PrivacyRequest request, Instant now) {
            return new Request(request.id(), request.type().name(), request.status().name(),
                    request.requestedAt(), request.completedAt(), request.cancelledAt(), request.graceEndsAt(),
                    request.deferralReason(), request.deferredUntil(), request.archiveExpiresAt(),
                    request.isArchiveDownloadable(now), request.isArchiveExpired(now));
        }
    }

    /**
     * Admin-visible request metadata; never includes export contents.
     *
     * @param id request id
     * @param userId subject account id
     * @param type request type
     * @param status lifecycle state
     * @param requestedAt request timestamp
     * @param completedAt completion timestamp, or null
     * @param cancelledAt cancellation timestamp, or null
     * @param graceEndsAt erasure grace expiry, or null
     * @param deferralReason deferral reason, or null
     * @param updatedAt last status update
     */
    public record AdminRequest(UUID id, UUID userId, String type, String status, Instant requestedAt,
            Instant completedAt, Instant cancelledAt, Instant graceEndsAt, String deferralReason,
            Instant updatedAt) {

        /**
         * Projects a stored request for administrators.
         *
         * @param request stored request
         * @return admin-safe view
         */
        public static AdminRequest from(PrivacyRequest request) {
            return new AdminRequest(request.id(), request.userId(), request.type().name(),
                    request.status().name(), request.requestedAt(), request.completedAt(),
                    request.cancelledAt(), request.graceEndsAt(), request.deferralReason(),
                    request.updatedAt());
        }
    }

    /**
     * Paged admin response.
     *
     * @param content page items
     * @param page zero-based page
     * @param size page size
     * @param totalElements total matching requests
     * @param totalPages total pages
     */
    public record Page(List<AdminRequest> content, int page, int size, long totalElements, int totalPages) {

        public Page {
            content = content == null ? List.of() : List.copyOf(content);
        }
    }
}
