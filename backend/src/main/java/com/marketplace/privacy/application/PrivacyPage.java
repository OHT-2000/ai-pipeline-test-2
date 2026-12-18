package com.marketplace.privacy.application;

import java.util.List;

/**
 * Paged collection envelope for admin privacy listings (FR-1310, AC-162).
 *
 * @param content page items
 * @param page zero-based page number
 * @param size requested page size
 * @param totalElements total matching items
 * @param totalPages total pages
 * @param <T> item type
 */
public record PrivacyPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public PrivacyPage {
        content = content == null ? List.of() : List.copyOf(content);
    }
}
