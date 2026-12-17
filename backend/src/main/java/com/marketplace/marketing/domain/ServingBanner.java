package com.marketplace.marketing.domain;

/**
 * A banner eligible for public serving plus its resolved media path and aggregate clicks.
 *
 * @param banner banner aggregate
 * @param storagePath server-generated relative media path
 * @param totalClicks aggregate clicks across all days
 */
public record ServingBanner(Banner banner, String storagePath, long totalClicks) {
}
