package com.marketplace.identity.domain;

import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/**
 * Persisted account identity and profile data (DB-001).
 *
 * @param id account id
 * @param email normalized email address
 * @param passwordHash Argon2id hash, never a plaintext password
 * @param displayName public display name
 * @param phone optional contact phone
 * @param city optional city
 * @param contactSharingEnabled opt-in seller contact sharing (RULE-906)
 * @param contactSharingUpdatedAt last sharing change
 * @param sessionInvalidBefore access tokens issued before this instant are rejected
 * @param status account lifecycle state
 * @param createdAt creation timestamp
 * @param updatedAt last profile update
 * @param version optimistic version
 */
@NamedInterface("identity")
public record Account(
        UUID id,
        String email,
        String passwordHash,
        String displayName,
        String phone,
        String city,
        boolean contactSharingEnabled,
        Instant contactSharingUpdatedAt,
        Instant sessionInvalidBefore,
        AccountStatus status,
        Instant createdAt,
        Instant updatedAt,
        int version) {
}
