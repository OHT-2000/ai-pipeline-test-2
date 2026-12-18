package com.marketplace.identity.application;

import org.springframework.modulith.NamedInterface;
import java.time.Instant;
import java.util.UUID;

/**
 * Erasure state exposed to a pending-deletion account at login (AC-148, AC-149).
 *
 * @param requestId erasure request id
 * @param status request status
 * @param graceEndsAt grace expiry
 * @param deferralReason deferral reason, or null
 * @param deferredUntil latest deferral instant, or null
 */
@NamedInterface("identity")
public record ErasureStatus(UUID requestId, String status, Instant graceEndsAt,
        String deferralReason, Instant deferredUntil) {
}
