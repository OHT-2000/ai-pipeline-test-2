package com.marketplace.platform.domain;

import java.util.List;
import java.util.Objects;

/**
 * A predictable business failure carried by {@link Result.Err} (ADR-003).
 *
 * <p>The code is the stable client contract; the message is human text that may change.
 */
public record DomainError(ErrorCode code, String message, List<FieldViolation> violations) {

    public DomainError {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public static DomainError of(ErrorCode code, String message) {
        return new DomainError(code, message, List.of());
    }

    public static DomainError validation(String message, List<FieldViolation> violations) {
        return new DomainError(ErrorCode.MARKETPLACE_VALIDATION_FAILED, message, violations);
    }

    public int status() {
        return code.status();
    }
}
