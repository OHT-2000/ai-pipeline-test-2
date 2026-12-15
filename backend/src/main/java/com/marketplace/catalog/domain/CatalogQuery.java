package com.marketplace.catalog.domain;

import java.time.Instant;

/**
 * Validated public catalog query.
 *
 * @param keyword trimmed keyword or null
 * @param categorySlug category slug or null
 * @param saleMode sale mode or null
 * @param minPriceMinor inclusive minimum current price or null
 * @param maxPriceMinor inclusive maximum current price or null
 * @param postedFrom inclusive publication lower bound or null
 * @param postedTo inclusive publication upper bound or null
 * @param sort one of newest, ending_soon, price_asc, price_desc
 * @param page zero-based page
 * @param size capped page size
 */
public record CatalogQuery(String keyword, String categorySlug, String saleMode, Long minPriceMinor,
        Long maxPriceMinor, Instant postedFrom, Instant postedTo, String sort, int page, int size) {
}
