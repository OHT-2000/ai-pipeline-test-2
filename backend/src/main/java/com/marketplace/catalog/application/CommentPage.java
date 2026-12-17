package com.marketplace.catalog.application;

import java.util.List;

/**
 * Deterministic page of public comments (FR-1401).
 *
 * @param content page items
 * @param page zero-based page
 * @param size effective page size
 * @param totalElements total visible comments
 * @param totalPages total page count
 * @param <T> item type
 */
public record CommentPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public CommentPage {
        content = List.copyOf(content);
    }
}
