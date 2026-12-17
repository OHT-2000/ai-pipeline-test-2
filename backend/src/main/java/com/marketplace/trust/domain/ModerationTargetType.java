package com.marketplace.trust.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Targets a moderation action can be recorded against (contracts/api-v1.md §11).
 */
public enum ModerationTargetType {
    LISTING, USER, COMMENT, REPORT;

    /**
     * Parses a wire value.
     *
     * @param value raw value, may be null
     * @return the matching target type, empty when the value is missing or unknown
     */
    public static Optional<ModerationTargetType> fromWire(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String cleaned = value.trim();
        return Arrays.stream(values()).filter(type -> type.name().equals(cleaned)).findFirst();
    }
}
