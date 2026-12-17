package com.marketplace.insight.application;

import com.marketplace.insight.domain.AuditEntryView;
import com.marketplace.insight.domain.InsightRepository;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the immutable audit log for administrators (FR-1205, AC-135).
 */
@Service
public class QueryAudit {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final InsightRepository repository;

    public QueryAudit(InsightRepository repository) {
        this.repository = repository;
    }

    /**
     * Queries audit rows filtered by target and/or actor.
     *
     * @param rawTargetType optional target type
     * @param rawTargetId optional target id
     * @param rawActorId optional actor id
     * @param rawPage optional zero-based page
     * @param rawSize optional page size
     * @return a page of audit rows or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<PageView<AuditEntryView>> execute(String rawTargetType, String rawTargetId, String rawActorId,
            String rawPage, String rawSize) {
        String targetType = trimToNull(rawTargetType);
        if (targetType != null && targetType.length() > 30) {
            return invalid("targetType", "must be at most 30 characters");
        }
        UUID targetId;
        try {
            targetId = parseUuid(rawTargetId);
        } catch (IllegalArgumentException ex) {
            return invalid("targetId", "must be a UUID");
        }
        UUID actorId;
        try {
            actorId = parseUuid(rawActorId);
        } catch (IllegalArgumentException ex) {
            return invalid("actorId", "must be a UUID");
        }
        int page;
        try {
            page = parseInt(rawPage, 0);
        } catch (NumberFormatException ex) {
            return invalid("page", "must be zero or greater");
        }
        if (page < 0) {
            return invalid("page", "must be zero or greater");
        }
        int size;
        try {
            size = parseInt(rawSize, DEFAULT_SIZE);
        } catch (NumberFormatException ex) {
            return invalid("size", "must be between 1 and " + MAX_SIZE);
        }
        if (size < 1 || size > MAX_SIZE) {
            return invalid("size", "must be between 1 and " + MAX_SIZE);
        }
        InsightRepository.AuditFilter filter = new InsightRepository.AuditFilter(
                targetType == null ? null : targetType.toUpperCase(Locale.ROOT), targetId, actorId);
        long total = repository.countAudit(filter);
        List<AuditEntryView> content = total == 0 ? List.of() : repository.findAudit(filter, page, size);
        int totalPages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return Result.ok(new PageView<>(content, page, size, total, totalPages));
    }

    private static UUID parseUuid(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("invalid UUID", ex);
        }
    }

    private static int parseInt(String raw, int fallback) {
        String value = trimToNull(raw);
        if (value == null) {
            return fallback;
        }
        return Integer.parseInt(value);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Result<PageView<AuditEntryView>> invalid(String field, String message) {
        return Result.err(new DomainError(ErrorCode.MARKETPLACE_INVALID_FILTER,
                "The audit filter is invalid", List.of(new FieldViolation(field, message))));
    }
}
