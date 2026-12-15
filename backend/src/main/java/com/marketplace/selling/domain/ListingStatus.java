package com.marketplace.selling.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Listing lifecycle (RULE-505).
 */
public enum ListingStatus {
    DRAFT, ACTIVE, SUSPENDED, ARCHIVED, SOLD, EXPIRED;

    public static Optional<ListingStatus> from(String value) {
        return Arrays.stream(values()).filter(candidate -> candidate.name().equals(value)).findFirst();
    }
}
