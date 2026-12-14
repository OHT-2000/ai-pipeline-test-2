package com.marketplace.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Single-use password-reset token (DB-005).
 *
 * @param id row id
 * @param userId owner
 * @param tokenHash SHA-256 of the opaque token
 * @param expiresAt expiry timestamp
 * @param usedAt consumption timestamp, or null
 * @param createdAt creation timestamp
 */
public record ResetToken(
        UUID id,
        UUID userId,
        byte[] tokenHash,
        Instant expiresAt,
        Instant usedAt,
        Instant createdAt) {

    public ResetToken {
        tokenHash = tokenHash.clone();
    }

    @Override
    public byte[] tokenHash() {
        return tokenHash.clone();
    }
}
