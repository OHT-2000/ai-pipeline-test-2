package com.marketplace.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Consent evidence row (DB-004).
 *
 * @param id row id
 * @param userId account id
 * @param type consent category
 * @param documentVersion accepted document version
 * @param grantedAt grant timestamp
 * @param revokedAt withdrawal timestamp, or null while active
 * @param source capture channel
 */
public record Consent(
        UUID id,
        UUID userId,
        ConsentType type,
        String documentVersion,
        Instant grantedAt,
        Instant revokedAt,
        String source) {
}
