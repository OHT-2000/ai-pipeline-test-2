package com.marketplace.platform.domain;

import java.util.UUID;

/**
 * Request correlation identifier (FR-104).
 *
 * <p>A valid UUID supplied by the client is kept unchanged; anything else is replaced by a new
 * random UUID.
 *
 * @param value the correlation identifier
 */
public record CorrelationId(String value) {

    public CorrelationId {
        if (!isValidUuid(value)) {
            throw new IllegalArgumentException("correlation id must be a UUID");
        }
    }

    public static CorrelationId fromHeader(String candidate) {
        return isValidUuid(candidate) ? new CorrelationId(candidate) : generate();
    }

    public static CorrelationId generate() {
        return new CorrelationId(UUID.randomUUID().toString());
    }

    public static boolean isValidUuid(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        try {
            return UUID.fromString(candidate).toString().equalsIgnoreCase(candidate);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
