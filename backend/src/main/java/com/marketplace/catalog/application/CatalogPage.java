package com.marketplace.catalog.application;

import java.util.List;

/**
 * Deterministic public catalog page (RULE-603).
 *
 * @param content page items
 * @param page zero-based page
 * @param size effective page size
 * @param totalElements total matching rows
 * @param totalPages total page count
 * @param <T> item type
 */
public record CatalogPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public CatalogPage {
        content = List.copyOf(content);
    }
}
