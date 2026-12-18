package com.marketplace.privacy.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One recorded privacy request (DB-025).
 *
 * @param id request id
 * @param userId subject account id
 * @param type export or erasure
 * @param status lifecycle state
 * @param requestedAt request timestamp
 * @param completedAt completion timestamp, or null while open
 * @param cancelledAt cancellation timestamp, or null
 * @param graceEndsAt erasure grace expiry, or null for exports
 * @param deferralReason reason the erasure is deferred, or null
 * @param deferredUntil latest deferral instant, or null
 * @param archivePath server-generated archive key, or null
 * @param archiveExpiresAt download expiry, or null
 * @param updatedAt last status update
 */
public record PrivacyRequest(
        UUID id,
        UUID userId,
        PrivacyRequestType type,
        PrivacyRequestStatus status,
        Instant requestedAt,
        Instant completedAt,
        Instant cancelledAt,
        Instant graceEndsAt,
        String deferralReason,
        Instant deferredUntil,
        String archivePath,
        Instant archiveExpiresAt,
        Instant updatedAt) {

    /**
     * Reports whether the archive link is still valid.
     *
     * @param now current instant
     * @return true when an archive exists and has not expired
     */
    public boolean isArchiveDownloadable(Instant now) {
        return archivePath != null && archiveExpiresAt != null && archiveExpiresAt.isAfter(now);
    }

    /**
     * Reports whether a prepared archive has expired.
     *
     * @param now current instant
     * @return true when an archive exists but its link has expired
     */
    public boolean isArchiveExpired(Instant now) {
        return archivePath != null && archiveExpiresAt != null && !archiveExpiresAt.isAfter(now);
    }
}
