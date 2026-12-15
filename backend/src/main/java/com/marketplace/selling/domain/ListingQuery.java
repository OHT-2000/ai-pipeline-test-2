package com.marketplace.selling.domain;

import java.util.UUID;

/**
 * Seller workspace filters (FR-508).
 *
 * @param sellerId owner id
 * @param status optional status filter
 * @param page zero-based page
 * @param size page size
 */
public record ListingQuery(UUID sellerId, String status, int page, int size) {
}
