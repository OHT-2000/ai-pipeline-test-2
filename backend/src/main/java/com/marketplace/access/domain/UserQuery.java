package com.marketplace.access.domain;

/**
 * Validated admin user-list filters.
 *
 * @param query optional email/display-name text
 * @param role optional role filter
 * @param status optional account status filter
 * @param page zero-based page
 * @param size page size
 */
public record UserQuery(String query, String role, String status, int page, int size) {
}
