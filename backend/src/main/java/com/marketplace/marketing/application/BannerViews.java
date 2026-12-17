package com.marketplace.marketing.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Marketing banner response payloads from contracts/api-v1.md §12.
 */
public final class BannerViews {

    private BannerViews() {
    }

    public record PublicBannerView(UUID id, String title, String imageUrl, String altText, String targetUrl,
            String slot) {
    }

    public record AdminBannerView(UUID id, String title, UUID mediaId, String imageUrl, String altText,
            String targetUrl, String slot, boolean active, int priority, Integer maxClicks, Instant startsAt,
            Instant endsAt, UUID createdBy, Instant createdAt, Instant updatedAt, Instant deletedAt,
            boolean deleted, int version) {
    }

    public record StatisticView(LocalDate date, long impressions, long clicks) {
    }

    public record BannerPage(List<AdminBannerView> content, int page, int size, long totalElements,
            int totalPages) {

        public BannerPage {
            content = List.copyOf(content);
        }
    }
}
