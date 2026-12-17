package com.marketplace.catalog.application;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Shared validation for the comment use cases (RULE-1401, RULE-1402).
 */
final class CommentInputs {

    static final int MAX_LENGTH = 1000;
    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 100;
    static final Set<String> PUBLIC_LISTING_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");

    private static final Pattern HTML_TAG =
            Pattern.compile("<\\s*/?\\s*[a-zA-Z][^>]*>|<\\s*[!?][^>]*>");

    private CommentInputs() {
    }

    static Optional<DomainError> bodyError(String rawBody) {
        String body = rawBody == null ? "" : rawBody.trim();
        if (body.isEmpty() || body.codePointCount(0, body.length()) > MAX_LENGTH
                || HTML_TAG.matcher(body).find()) {
            return Optional.of(new DomainError(ErrorCode.MARKETPLACE_INVALID_MESSAGE,
                    "Comments must be 1-1000 characters of plain text without HTML",
                    List.of(new FieldViolation("body",
                            "must be 1-1000 characters of plain text without HTML"))));
        }
        return Optional.empty();
    }

    static String body(String rawBody) {
        return rawBody == null ? "" : rawBody.trim();
    }

    static boolean publicListing(String status) {
        return status != null && PUBLIC_LISTING_STATUSES.contains(status);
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

    static DomainError invalidFilter(String message) {
        return DomainError.of(ErrorCode.MARKETPLACE_INVALID_FILTER, message);
    }

    private static int integer(String value, int fallback) {
        String cleaned = value == null ? null : value.trim();
        return cleaned == null || cleaned.isEmpty() ? fallback : Integer.parseInt(cleaned);
    }
}
