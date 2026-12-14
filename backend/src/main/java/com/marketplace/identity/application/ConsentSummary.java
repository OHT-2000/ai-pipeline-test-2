package com.marketplace.identity.application;

import java.time.Instant;

/**
 * Consent evidence in a profile response.
 *
 * @param type consent category
 * @param documentVersion accepted version
 * @param grantedAt grant time
 * @param revokedAt withdrawal time, or null
 */
public record ConsentSummary(String type, String documentVersion, Instant grantedAt, Instant revokedAt) {
}
