package com.marketplace.identity.application;

/**
 * Registration input (FR-301).
 *
 * @param email email address
 * @param password plaintext password, never logged
 * @param displayName public display name
 * @param phone optional phone
 * @param city optional city
 * @param acceptedTerms terms acceptance
 * @param acceptedPrivacy privacy acceptance
 * @param marketingOptIn optional marketing consent
 * @param termsVersion accepted terms version
 * @param privacyVersion accepted privacy version
 */
public record RegistrationCommand(
        String email,
        String password,
        String displayName,
        String phone,
        String city,
        boolean acceptedTerms,
        boolean acceptedPrivacy,
        Boolean marketingOptIn,
        String termsVersion,
        String privacyVersion) {
}
