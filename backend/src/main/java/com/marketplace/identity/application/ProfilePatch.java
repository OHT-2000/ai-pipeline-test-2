package com.marketplace.identity.application;

/**
 * Optional profile changes (FR-307, AC-028).
 *
 * @param displayName new display name, or null
 * @param phone new phone, or null
 * @param city new city, or null
 * @param contactSharingEnabled new sharing setting, or null
 * @param marketingOptIn new marketing consent, or null to leave it unchanged
 */
public record ProfilePatch(
        String displayName,
        String phone,
        String city,
        Boolean contactSharingEnabled,
        Boolean marketingOptIn) {
}
