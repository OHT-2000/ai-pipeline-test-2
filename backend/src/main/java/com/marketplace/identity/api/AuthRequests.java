package com.marketplace.identity.api;

/**
 * Request bodies for authentication endpoints (contracts/api-v1.md §3).
 */
public final class AuthRequests {

    private AuthRequests() {
    }

    /**
     * Registration body.
     *
     * @param email email address
     * @param password password
     * @param displayName display name
     * @param phone optional phone
     * @param city optional city
     * @param acceptedTerms terms acceptance
     * @param acceptedPrivacy privacy acceptance
     * @param marketingOptIn optional marketing consent
     * @param termsVersion accepted terms version
     * @param privacyVersion accepted privacy version
     */
    public record Register(
            String email,
            String password,
            String displayName,
            String phone,
            String city,
            Boolean acceptedTerms,
            Boolean acceptedPrivacy,
            Boolean marketingOptIn,
            String termsVersion,
            String privacyVersion) {
    }

    /**
     * Login body.
     *
     * @param email email address
     * @param password password
     */
    public record Login(String email, String password) {
    }

    /**
     * Password-reset request body.
     *
     * @param email email address
     */
    public record ResetRequest(String email) {
    }

    /**
     * Password-reset confirmation body.
     *
     * @param token reset token
     * @param newPassword new password
     */
    public record ResetConfirm(String token, String newPassword) {
    }

    /**
     * Password-change body.
     *
     * @param currentPassword current password
     * @param newPassword new password
     */
    public record PasswordChange(String currentPassword, String newPassword) {
    }

    /**
     * Profile patch body.
     *
     * @param displayName new display name
     * @param phone new phone
     * @param city new city
     * @param contactSharingEnabled new sharing setting
     * @param marketingOptIn new marketing consent, or null to leave it unchanged
     */
    public record ProfilePatch(String displayName, String phone, String city, Boolean contactSharingEnabled,
            Boolean marketingOptIn) {
    }
}
