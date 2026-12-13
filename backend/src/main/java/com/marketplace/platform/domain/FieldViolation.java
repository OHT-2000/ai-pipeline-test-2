package com.marketplace.platform.domain;

import java.util.Objects;

/**
 * One validation-shaped problem attached to a request field (RULE-101).
 *
 * @param field the offending request field name
 * @param message human readable, non-sensitive explanation
 */
public record FieldViolation(String field, String message) {

    public FieldViolation {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(message, "message");
    }
}
