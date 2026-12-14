package com.marketplace.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Refresh-token family member (DB-003).
 *
 * @param id row id
 * @param userId owner
 * @param familyId token family id
 * @param tokenHash SHA-256 of the opaque token
 * @param issuedAt issue timestamp
 * @param expiresAt expiry timestamp
 * @param revokedAt revocation timestamp, or null
 * @param replacedById successor token id, or null
 */
public record RefreshToken(
        UUID id,
        UUID userId,
        UUID familyId,
        byte[] tokenHash,
        Instant issuedAt,
        Instant expiresAt,
        Instant revokedAt,
        UUID replacedById) {

    public RefreshToken {
        tokenHash = tokenHash.clone();
    }

    @Override
    public byte[] tokenHash() {
        return tokenHash.clone();
    }
}
