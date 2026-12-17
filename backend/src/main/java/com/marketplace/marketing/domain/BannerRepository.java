package com.marketplace.marketing.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for marketing banners and their aggregate daily statistics.
 */
public interface BannerRepository {

    UUID insert(String title, UUID mediaId, String altText, String targetUrl, String slot, boolean active,
            int priority, Integer maxClicks, Instant startsAt, Instant endsAt, UUID createdBy, Instant now);

    Optional<Banner> findById(UUID id);

    int update(UUID id, String title, UUID mediaId, String altText, String targetUrl, String slot,
            boolean active, int priority, Integer maxClicks, Instant startsAt, Instant endsAt,
            int expectedVersion, Instant now);

    int softDelete(UUID id, Instant now);

    List<ServingBanner> findServingCandidates(BannerSlot slot, Instant now);

    Optional<ServingBanner> findServingById(UUID id, Instant now);

    List<Banner> findAdmin(Boolean active, int page, int size);

    long countAdmin(Boolean active);

    void incrementImpression(UUID id, LocalDate date);

    void incrementClick(UUID id, LocalDate date);

    List<DailyStatistic> findStatistics(UUID id, LocalDate from, LocalDate to);

    Optional<MediaInfo> findMedia(UUID mediaId);

    /**
     * Minimal media metadata needed to validate and resolve a banner image.
     *
     * @param id media id
     * @param storagePath server-generated relative path
     * @param purpose LISTING or BANNER
     * @param status PENDING, READY, ATTACHED or DELETED
     */
    record MediaInfo(UUID id, String storagePath, String purpose, String status) {
    }
}
