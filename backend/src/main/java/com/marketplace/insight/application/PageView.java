package com.marketplace.insight.application;

import java.util.List;

/**
 * Paged collection envelope from contracts/api-v1.md (FR-1205).
 *
 * @param content page items
 * @param page zero-based page number
 * @param size requested page size
 * @param totalElements total matching items
 * @param totalPages total pages
 * @param <T> item type
 */
public record PageView<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public PageView {
        content = content == null ? List.of() : List.copyOf(content);
    }
}
