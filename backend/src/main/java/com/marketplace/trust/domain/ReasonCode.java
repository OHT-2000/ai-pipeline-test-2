package com.marketplace.trust.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Report and takedown reason codes from contracts/api-v1.md §11 (RULE-1001).
 */
public enum ReasonCode {
    PROHIBITED_ITEM("Prohibited item"),
    FRAUD("Fraud or scam"),
    MISLEADING("Misleading listing"),
    OFFENSIVE("Offensive content"),
    SPAM("Spam"),
    OTHER("Other");

    private final String label;

    ReasonCode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * Parses a wire value.
     *
     * @param value raw value, may be null
     * @return the matching reason code, empty when the value is missing or unknown
     */
    public static Optional<ReasonCode> fromWire(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String cleaned = value.trim();
        return Arrays.stream(values()).filter(code -> code.name().equals(cleaned)).findFirst();
    }
}
