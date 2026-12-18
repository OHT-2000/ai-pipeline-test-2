package com.marketplace.privacy.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Deterministic anonymization values that satisfy {@code chk_user_deleted_anonymized} (RULE-1303).
 *
 * @param userId pseudonymous account id that stays intact
 * @param email non-routable placeholder address
 * @param displayName public replacement display name
 * @param anonymizedAt anonymization timestamp
 */
public record AnonymizationPlan(UUID userId, String email, String displayName, Instant anonymizedAt) {

    /** Replacement display name required by the schema check. */
    public static final String DELETED_DISPLAY_NAME = "Deleted user";

    private static final String PLACEHOLDER_PREFIX = "deleted+";
    private static final String PLACEHOLDER_DOMAIN = "@invalid";

    public AnonymizationPlan {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(anonymizedAt, "anonymizedAt");
        if (!email.equals(emailFor(userId))) {
            throw new IllegalArgumentException("Anonymized email must be the deterministic placeholder");
        }
        if (!DELETED_DISPLAY_NAME.equals(displayName)) {
            throw new IllegalArgumentException("Anonymized display name must be 'Deleted user'");
        }
    }

    /**
     * Builds the non-routable placeholder for an account id.
     *
     * @param userId account id
     * @return {@code deleted+<sha256>@invalid}
     */
    public static String emailFor(UUID userId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(userId.toString().getBytes(StandardCharsets.UTF_8));
            return PLACEHOLDER_PREFIX + HexFormat.of().formatHex(digest) + PLACEHOLDER_DOMAIN;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required by the JVM", ex);
        }
    }

    /**
     * Builds the anonymization plan for one account.
     *
     * @param userId account id
     * @param now anonymization instant
     * @return plan with the deterministic placeholder values
     */
    public static AnonymizationPlan forUser(UUID userId, Instant now) {
        return new AnonymizationPlan(userId, emailFor(userId), DELETED_DISPLAY_NAME, now);
    }
}
