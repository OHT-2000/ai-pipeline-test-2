package com.marketplace.marketing.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Marketing banner aggregate (DB-022).
 *
 * @param id banner id
 * @param title display title
 * @param mediaId attached banner image media id
 * @param altText accessible image description
 * @param targetUrl absolute https click target
 * @param slot placement
 * @param active whether the banner may serve
 * @param priority lower values serve first
 * @param maxClicks optional aggregate click cap, null means uncapped
 * @param startsAt inclusive serving window start
 * @param endsAt exclusive serving window end
 * @param createdBy admin who created the banner
 * @param createdAt creation instant
 * @param updatedAt last update instant
 * @param deletedAt soft-delete instant, null while live
 * @param version optimistic locking version
 */
public record Banner(UUID id, String title, UUID mediaId, String altText, String targetUrl, BannerSlot slot,
        boolean active, int priority, Integer maxClicks, Instant startsAt, Instant endsAt, UUID createdBy,
        Instant createdAt, Instant updatedAt, Instant deletedAt, int version) {

    public boolean deleted() {
        return deletedAt != null;
    }
}
