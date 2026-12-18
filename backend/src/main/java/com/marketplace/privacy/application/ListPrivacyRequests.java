package com.marketplace.privacy.application;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.api.PrivacyViews;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequestStatus;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Paginated admin privacy request list (FR-1310, AC-162, AC-195).
 */
@Service
public class ListPrivacyRequests {

    private static final int MAX_PAGE_SIZE = 100;

    private final PrivacyRepository repository;

    public ListPrivacyRequests(PrivacyRepository repository) {
        this.repository = repository;
    }

    /**
     * Returns request metadata with optional type and status filters.
     *
     * @param rawType optional request type
     * @param rawStatus optional request status
     * @param rawPage optional zero-based page
     * @param rawSize optional page size
     * @return page of admin-safe metadata or a filter error
     */
    @Transactional(readOnly = true)
    public Result<PrivacyViews.Page> execute(String rawType, String rawStatus, String rawPage, String rawSize) {
        PrivacyRequestType type;
        PrivacyRequestStatus status;
        int page;
        int size;
        try {
            type = parseType(rawType);
            status = parseStatus(rawStatus);
            page = parsePage(rawPage);
            size = parseSize(rawSize);
        } catch (IllegalArgumentException ex) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_FILTER, ex.getMessage()));
        }
        List<PrivacyViews.AdminRequest> content = repository
                .findRequestsPage(type, status, page, size).stream()
                .map(PrivacyViews.AdminRequest::from)
                .toList();
        long total = repository.countRequests(type, status);
        int totalPages = (int) Math.ceil((double) total / size);
        return Result.ok(new PrivacyViews.Page(content, page, size, total, totalPages));
    }

    private static PrivacyRequestType parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return PrivacyRequestType.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown request type");
        }
    }

    private static PrivacyRequestStatus parseStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return PrivacyRequestStatus.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown request status");
        }
    }

    private static int parsePage(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            int page = Integer.parseInt(raw);
            if (page < 0) {
                throw new IllegalArgumentException("page must be zero or greater");
            }
            return page;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("page must be a number");
        }
    }

    private static int parseSize(String raw) {
        if (raw == null || raw.isBlank()) {
            return 20;
        }
        try {
            int size = Integer.parseInt(raw);
            if (size < 1 || size > MAX_PAGE_SIZE) {
                throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
            }
            return size;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("size must be a number");
        }
    }
}
