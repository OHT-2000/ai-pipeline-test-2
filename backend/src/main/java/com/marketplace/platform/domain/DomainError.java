package com.marketplace.platform.domain;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A predictable business failure carried by {@link Result.Err} (ADR-003).
 *
 * <p>The code is the stable client contract; the message is human text that may change.
 */
public record DomainError(ErrorCode code, String message, List<FieldViolation> violations,
        Map<String, Object> meta) {

    public DomainError {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        violations = violations == null ? List.of() : List.copyOf(violations);
        meta = meta == null ? Map.of() : Map.copyOf(meta);
    }

    public DomainError(ErrorCode code, String message, List<FieldViolation> violations) {
        this(code, message, violations, Map.of());
    }

    public static DomainError of(ErrorCode code, String message) {
        return new DomainError(code, message, List.of());
    }

    public static DomainError of(ErrorCode code, String message, Map<String, Object> meta) {
        return new DomainError(code, message, List.of(), meta);
    }

    public static DomainError validation(String message, List<FieldViolation> violations) {
        return new DomainError(ErrorCode.MARKETPLACE_VALIDATION_FAILED, message, violations);
    }

    public DomainError withMeta(Map<String, Object> extraMeta) {
        return new DomainError(code, message, violations, extraMeta);
    }

    public int status() {
        return code.status();
    }
}
