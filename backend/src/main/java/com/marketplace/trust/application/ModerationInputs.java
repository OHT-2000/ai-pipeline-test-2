package com.marketplace.trust.application;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.trust.domain.ReasonCode;
import java.util.List;
import java.util.Optional;

/**
 * Shared request parsing and validation for the moderation use cases.
 */
final class ModerationInputs {

    static final int MAX_NOTES = 1000;
    static final int MAX_SIZE = 100;
    static final int DEFAULT_SIZE = 20;

    private ModerationInputs() {
    }

    static DomainError validation(String field, String message) {
        return new DomainError(ErrorCode.MARKETPLACE_VALIDATION_FAILED, message,
                List.of(new FieldViolation(field, message)));
    }

    static DomainError invalidFilter(String message) {
        return DomainError.of(ErrorCode.MARKETPLACE_INVALID_FILTER, message);
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    static Optional<DomainError> notesError(String notes) {
        String cleaned = trimToNull(notes);
        return cleaned != null && cleaned.length() > MAX_NOTES
                ? Optional.of(validation("notes", "Notes must be 1000 characters or fewer"))
                : Optional.empty();
    }

    static Optional<DomainError> detailsError(String details) {
        String cleaned = trimToNull(details);
        return cleaned != null && cleaned.length() > MAX_NOTES
                ? Optional.of(validation("details", "Details must be 1000 characters or fewer"))
                : Optional.empty();
    }

    static Optional<DomainError> pageError(String page, String size) {
        int pageNumber;
        int pageSize;
        try {
            pageNumber = integer(page, 0);
            pageSize = integer(size, DEFAULT_SIZE);
        } catch (NumberFormatException ex) {
            return Optional.of(invalidFilter("Pagination values must be integers"));
        }
        return pageNumber < 0 || pageSize <= 0
                ? Optional.of(invalidFilter("Pagination values are out of range"))
                : Optional.empty();
    }

    static int page(String page) {
        return integer(page, 0);
    }

    static int size(String size) {
        return Math.min(integer(size, DEFAULT_SIZE), MAX_SIZE);
    }

    /**
     * Resolves a required reason code.
     *
     * @param value raw wire value
     * @return the reason code or a validation error
     */
    static ReasonChoice reasonCode(String value) {
        return ReasonCode.fromWire(value).map(ReasonChoice::ok)
                .orElseGet(() -> new ReasonChoice(null, validation("reasonCode", "Choose a reason code")));
    }

    private static int integer(String value, int fallback) {
        String cleaned = trimToNull(value);
        return cleaned == null ? fallback : Integer.parseInt(cleaned);
    }

    /**
     * Parsed reason code or its validation error.
     *
     * @param value parsed reason code, null on failure
     * @param error validation error, null on success
     */
    record ReasonChoice(ReasonCode value, DomainError error) {

        static ReasonChoice ok(ReasonCode value) {
            return new ReasonChoice(value, null);
        }

        boolean failed() {
            return error != null;
        }
    }
}
