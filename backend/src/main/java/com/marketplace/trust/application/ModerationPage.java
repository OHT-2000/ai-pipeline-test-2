package com.marketplace.trust.application;

import java.util.List;

/**
 * Paged moderation list from contracts/api-v1.md §11.
 *
 * @param content page content
 * @param page zero-based page number
 * @param size page size
 * @param totalElements total matching rows
 * @param totalPages total pages
 * @param <T> row type
 */
public record ModerationPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public ModerationPage {
        content = List.copyOf(content);
    }
}
