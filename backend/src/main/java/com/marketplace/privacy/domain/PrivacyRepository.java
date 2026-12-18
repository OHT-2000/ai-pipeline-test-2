package com.marketplace.privacy.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for privacy requests, export assembly and anonymization (DB-001, DB-025).
 */
public interface PrivacyRepository {

    /**
     * Inserts a request row.
     *
     * @param userId subject account id
     * @param type request type
     * @param status initial status
     * @param requestedAt request time
     * @param graceEndsAt erasure grace expiry, or null for exports
     * @param deferralReason deferral reason, or null
     * @param deferredUntil latest deferral instant, or null
     * @return the new request id
     */
    UUID insertRequest(UUID userId, PrivacyRequestType type, PrivacyRequestStatus status, Instant requestedAt,
            Instant graceEndsAt, String deferralReason, Instant deferredUntil);

    Optional<PrivacyRequest> findRequest(UUID id);

    Optional<PrivacyRequest> findOpenRequest(UUID userId, PrivacyRequestType type);

    Optional<PrivacyRequest> findLatestExportRequest(UUID userId);

    List<PrivacyRequest> findRequestsByUser(UUID userId);

    /**
     * Finds erasure requests whose grace period has elapsed.
     *
     * @param now current instant
     * @param limit batch size
     * @return due requests, oldest first
     */
    List<PrivacyRequest> findDueErasureRequests(Instant now, int limit);

    /**
     * Completes an open request.
     *
     * @param id request id
     * @param completedAt completion time
     * @return true when the request was open
     */
    boolean markCompleted(UUID id, Instant completedAt);

    boolean markCancelled(UUID id, Instant at);

    boolean markDeferred(UUID id, String reason, Instant deferredUntil, Instant at);

    /**
     * Attaches an archive to an open export request.
     *
     * @param id request id
     * @param archivePath relative storage key
     * @param expiresAt download expiry
     * @param completedAt completion time
     * @param updatedAt update time
     * @return true when the request was still open and one row changed
     */
    boolean attachArchive(UUID id, String archivePath, Instant expiresAt, Instant completedAt, Instant updatedAt);

    /**
     * Finds completed exports whose download link has expired.
     *
     * @param now current instant
     * @param limit batch size
     * @return requests with an archive path, oldest first
     */
    List<PrivacyRequest> findExpiredExportArchives(Instant now, int limit);

    /**
     * Clears an expired archive reference after its file has been removed.
     *
     * @param id request id
     * @param at update time
     * @return true when one row changed
     */
    boolean clearArchive(UUID id, Instant at);

    List<PrivacyRequest> findRequestsPage(PrivacyRequestType type, PrivacyRequestStatus status, int page, int size);

    long countRequests(PrivacyRequestType type, PrivacyRequestStatus status);

    /**
     * Applies an admin status change only when the request is still in the expected state.
     *
     * @param id request id
     * @param from expected current status
     * @param to new status
     * @param at change time
     * @return true when exactly one row changed
     */
    boolean updateStatus(UUID id, PrivacyRequestStatus from, PrivacyRequestStatus to, Instant at);

    void insertAudit(UUID actorId, String actorRoles, String action, String targetType, UUID targetId,
            String metadata, Instant at);

    Optional<AccountState> lockAccount(UUID userId);

    boolean markPendingDeletion(UUID userId, Instant at);

    /**
     * Restores a pending-deletion account to ACTIVE.
     *
     * @param userId account id
     * @param at update time
     * @return true when the account was pending deletion
     */
    boolean restoreActive(UUID userId, Instant at);

    /**
     * Invalidates access tokens issued before the cutoff without touching the profile version.
     *
     * @param userId account id
     * @param cutoff latest accepted token issue time
     */
    void invalidateSessionsBefore(UUID userId, Instant cutoff);

    boolean hasPaidObligations(UUID userId);

    boolean hasOpenAuctions(UUID userId);

    boolean isLastActiveAdmin(UUID userId);

    int cancelAwaitingPaymentOrders(UUID userId, Instant at);

    int archiveListings(UUID userId, Instant at);

    /**
     * Detaches and marks the account's listing images deleted.
     *
     * @param userId seller account id
     * @return stored relative paths still to remove from the media volume
     */
    List<String> detachListingImages(UUID userId);

    List<PendingMedia> findPendingMediaDeletions(int limit);

    void deleteMediaRow(UUID mediaId);

    int deleteRoles(UUID userId);

    int deleteRefreshTokens(UUID userId);

    /**
     * Revokes every active refresh token for an account.
     *
     * @param userId account id
     * @param at revocation time
     * @return number of revoked tokens
     */
    int revokeAllRefreshTokens(UUID userId, Instant at);

    int deleteResetTokens(UUID userId);

    int softDeleteComments(UUID userId, Instant at);

    int softDeleteInquiryMessages(UUID userId, Instant at);

    void anonymizeAccount(AnonymizationPlan plan);

    Map<String, Object> exportProfile(UUID userId);

    List<Map<String, Object>> exportConsents(UUID userId);

    List<Map<String, Object>> exportListings(UUID userId);

    List<Map<String, Object>> exportBids(UUID userId);

    List<Map<String, Object>> exportOrders(UUID userId);

    List<Map<String, Object>> exportPayments(UUID userId);

    List<Map<String, Object>> exportRatings(UUID userId);

    List<Map<String, Object>> exportComments(UUID userId);

    List<Map<String, Object>> exportInquiryThreads(UUID userId);

    List<Map<String, Object>> exportInquiryMessages(UUID userId);

    List<Map<String, Object>> exportReports(UUID userId);

    List<Map<String, Object>> exportAuditEntries(UUID userId);

    int deleteExpiredRefreshTokens(Instant cutoff);

    int deleteOldLoginAttempts(Instant cutoff);

    int deleteOldIdempotencyKeys(Instant cutoff);

    int deleteOldMetrics(LocalDate cutoff);

    int deleteOldBannerStats(LocalDate cutoff);

    /**
     * Minimal account state needed by erasure decisions.
     *
     * @param id account id
     * @param status lifecycle status
     * @param contactSharingEnabled current sharing flag
     */
    record AccountState(UUID id, String status, boolean contactSharingEnabled) {
    }

    /**
     * Media row still waiting for its stored object to be removed.
     *
     * @param id media id
     * @param storagePath relative storage path
     */
    record PendingMedia(UUID id, String storagePath) {
    }
}
