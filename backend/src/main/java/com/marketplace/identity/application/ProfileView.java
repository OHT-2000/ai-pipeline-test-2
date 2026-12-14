package com.marketplace.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Owner profile response (FR-307).
 *
 * @param id account id
 * @param email account email; null when contact sharing is disabled (AC-028)
 * @param displayName display name
 * @param phone phone; null when contact sharing is disabled (AC-028)
 * @param city city
 * @param contactSharingEnabled sharing setting
 * @param roles effective roles
 * @param status account status
 * @param createdAt creation time
 * @param consents consent evidence
 */
public record ProfileView(
        UUID id,
        String email,
        String displayName,
        String phone,
        String city,
        boolean contactSharingEnabled,
        List<String> roles,
        String status,
        Instant createdAt,
        List<ConsentSummary> consents) {

    public ProfileView {
        roles = List.copyOf(roles);
        consents = List.copyOf(consents);
    }
}
