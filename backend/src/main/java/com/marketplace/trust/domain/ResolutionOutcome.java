package com.marketplace.trust.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * Allowed resolution outcomes for a report (RULE-1005).
 */
public enum ResolutionOutcome {
    ACTIONED, DISMISSED;

    /**
     * Parses a wire value.
     *
     * @param value raw value, may be null
     * @return the matching outcome, empty when the value is missing or unknown
     */
    public static Optional<ResolutionOutcome> fromWire(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String cleaned = value.trim();
        return Arrays.stream(values()).filter(outcome -> outcome.name().equals(cleaned)).findFirst();
    }
}
