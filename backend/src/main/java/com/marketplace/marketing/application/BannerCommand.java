package com.marketplace.marketing.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Validated input for creating or replacing a banner.
 *
 * @param title display title
 * @param mediaId banner image media id
 * @param altText accessible image description
 * @param targetUrl absolute https target
 * @param slot placement
 * @param startsAt inclusive serving window start
 * @param endsAt exclusive serving window end
 * @param active whether the banner may serve
 * @param priority ordering priority
 * @param maxClicks optional aggregate click cap
 * @param version optimistic version for updates
 */
public record BannerCommand(String title, UUID mediaId, String altText, String targetUrl, String slot,
        Instant startsAt, Instant endsAt, Boolean active, Integer priority, Integer maxClicks,
        Integer version) {
}
