package com.marketplace.selling.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Approved selling model (Q-001).
 */
public enum SaleMode {
    FIXED_PRICE, AUCTION;

    public static Optional<SaleMode> from(String value) {
        return Arrays.stream(values()).filter(candidate -> candidate.name().equals(value)).findFirst();
    }
}
