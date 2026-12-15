package com.marketplace.selling.application;

import java.util.List;

/**
 * Deterministic page response for seller listings.
 *
 * @param content page content
 * @param page zero-based page
 * @param size page size
 * @param totalElements total matching rows
 * @param totalPages total page count
 * @param <T> item type
 */
public record SellingPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public SellingPage {
        content = List.copyOf(content);
    }
}
