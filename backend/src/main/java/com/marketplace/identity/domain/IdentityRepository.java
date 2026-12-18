package com.marketplace.identity.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/**
 * Persistence port for identity aggregates and append-only evidence.
 */
@NamedInterface("identity")
public interface IdentityRepository {

    Optional<Account> findAccountByEmail(String email);

    Optional<Account> findAccountById(UUID id);

    UUID insertAccount(String email, String passwordHash, String displayName, String phone, String city,
            Instant now);

    void addRole(UUID userId, String role, Instant now);

    List<String> findRoles(UUID userId);

    void updateLastLogin(UUID userId, Instant now);

    void updatePasswordHash(UUID userId, String passwordHash, Instant now);

    /**
     * Cancels a pending erasure request by returning the account to ACTIVE.
     *
     * @param userId account id
     * @param now transition time
     * @return true when the account was pending deletion
     */
    boolean cancelDeletion(UUID userId, Instant now);

    /**
     * Reports whether an erasure request is still open for the account.
     *
     * @param userId account id
     * @return true when a REQUESTED or DEFERRED erasure request exists
     */
    boolean hasOpenErasure(UUID userId);

    /**
     * Reports whether the open erasure request is still inside its grace period.
     *
     * @param userId account id
     * @param now current instant
     * @return true when the grace period has not ended
     */
    boolean isErasureGraceOpen(UUID userId, Instant now);

    /**
     * Cancels the open erasure request when the account leaves the grace period.
     *
     * @param userId account id
     * @param now cancellation time
     * @return true when an open request was cancelled
     */
    boolean cancelOpenPrivacyRequest(UUID userId, Instant now);

    /**
     * Invalidates access tokens issued before the cutoff without touching the profile version.
     *
     * @param userId account id
     * @param cutoff latest accepted token issue time
     */
    void invalidateSessionsBefore(UUID userId, Instant cutoff);

    void updateProfile(UUID userId, String displayName, String phone, String city,
            boolean contactSharingEnabled, Instant contactSharingUpdatedAt, Instant now);

    List<Consent> findConsents(UUID userId);

    void insertConsent(UUID userId, ConsentType type, String documentVersion, Instant grantedAt,
            Instant revokedAt, String source);

    void revokeLatestConsent(UUID userId, ConsentType type, Instant revokedAt);

    void insertRefreshToken(UUID id, UUID userId, UUID familyId, byte[] tokenHash, Instant issuedAt,
            Instant expiresAt);

    Optional<RefreshToken> findRefreshToken(byte[] tokenHash);

    void revokeRefreshToken(UUID id, Instant revokedAt);

    boolean consumeRefreshToken(UUID oldId, UUID newId, Instant revokedAt);

    void deleteRefreshToken(UUID id);

    void revokeFamily(UUID familyId, Instant revokedAt);

    void revokeAllRefreshTokens(UUID userId, Instant revokedAt);

    void insertResetToken(UUID id, UUID userId, byte[] tokenHash, Instant expiresAt, Instant createdAt);

    Optional<ResetToken> findResetToken(byte[] tokenHash);

    void consumeResetTokens(UUID userId, Instant usedAt);

    /**
     * Atomically marks one reset token as used.
     *
     * @param tokenId reset-token id
     * @param usedAt consumption time
     * @return true when this caller claimed the unused token
     */
    boolean claimResetToken(UUID tokenId, Instant usedAt);

    void recordLoginAttempt(UUID userId, String emailHash, String ipHash, boolean success, Instant at);

    int consecutiveFailures(String emailHash, Instant since);

    Optional<Instant> lastFailure(String emailHash);

    void insertAudit(UUID actorId, String action, String targetType, UUID targetId, String metadata,
            Instant at);
}
