package com.marketplace.access.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Roles an administrator may grant or revoke (FR-403, FR-407).
 */
public enum AdminRole {
    MODERATOR,
    ADMIN;

    public static Optional<AdminRole> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(role -> role.name().equals(value)).findFirst();
    }
}
