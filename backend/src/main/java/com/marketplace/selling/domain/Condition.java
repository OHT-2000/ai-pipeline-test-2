package com.marketplace.selling.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Listing condition (RULE-501).
 */
public enum Condition {
    NEW, LIKE_NEW, GOOD, FAIR, FOR_PARTS;

    public static Optional<Condition> from(String value) {
        return Arrays.stream(values()).filter(candidate -> candidate.name().equals(value)).findFirst();
    }
}
