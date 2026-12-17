package com.marketplace.marketing.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Request bodies for the marketing banner endpoints (contracts/api-v1.md §12).
 */
public final class BannerRequests {

    private BannerRequests() {
    }

    public record BannerRequest(String title, UUID mediaId, String altText, String targetUrl, String slot,
            Instant startsAt, Instant endsAt, Boolean active, Integer priority, Integer maxClicks,
            Integer version) {
    }
}
