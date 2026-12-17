package com.marketplace.marketing.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.marketing.domain.Banner;
import com.marketplace.marketing.domain.BannerRepository;
import com.marketplace.marketing.domain.BannerSlot;
import com.marketplace.marketing.domain.DailyStatistic;
import com.marketplace.marketing.domain.ServingBanner;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.MediaStorage;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Marketing banner use cases (FR-1101..FR-1107, RULE-1101..RULE-1107).
 *
 * <p>Public measurement is anonymous: no cookie, IP, fingerprint or user identifier is stored. Counting
 * failures never block a click redirect.
 */
@Service
public class BannerService {

    private static final Logger LOG = LoggerFactory.getLogger(BannerService.class);
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_STAT_RANGE_DAYS = 3660;
    private static final int MAX_TARGET_LENGTH = 2048;

    private final BannerRepository repository;
    private final MediaStorage storage;
    private final ClockPort clock;
    private final MetricRecorder metrics;

    public BannerService(BannerRepository repository, MediaStorage storage, ClockPort clock,
            MetricRecorder metrics) {
        this.repository = repository;
        this.storage = storage;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Lists banners eligible for an anonymous slot (FR-1103, RULE-1101, RULE-1103, RULE-1107).
     *
     * @param rawSlot contract slot value
     * @return ordered public banners or a validation error
     */
    @Transactional(readOnly = true)
    public Result<List<BannerViews.PublicBannerView>> listServing(String rawSlot) {
        Optional<BannerSlot> slot = BannerSlot.from(trimToNull(rawSlot));
        if (slot.isEmpty()) {
            return Result.err(DomainError.validation("Request validation failed", List.of(
                    new FieldViolation("slot",
                            "Slot is required and must be HOME_HERO, CATALOG_SIDE or LISTING_DETAIL"))));
        }
        BannerSlot placement = slot.orElseThrow();
        Instant now = clock.now();
        List<BannerViews.PublicBannerView> views = repository.findServingCandidates(placement, now).stream()
                .filter(candidate -> mediaReadable(candidate.storagePath()))
                .limit(placement.maxServing())
                .map(candidate -> publicView(candidate.banner()))
                .toList();
        return Result.ok(views);
    }

    /**
     * Records one impression for the current UTC day (FR-1104, AC-123).
     *
     * @param id banner id
     * @return success or not-found when the banner is no longer served
     */
    @Transactional
    public Result<Boolean> recordImpression(UUID id) {
        Instant now = clock.now();
        Optional<ServingBanner> serving = servable(id, now);
        if (serving.isEmpty()) {
            return notFound();
        }
        repository.incrementImpression(id, utcDate(now));
        metrics.increment(MetricName.BANNER_IMPRESSIONS_TOTAL);
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Records one click and resolves the redirect target (FR-1105, AC-123, AC-128).
     *
     * <p>A counting failure is logged and never blocks the redirect.
     *
     * @param id banner id
     * @return target URL or not-found when the banner is no longer served
     */
    public Result<String> recordClick(UUID id) {
        Instant now = clock.now();
        Optional<ServingBanner> serving = servable(id, now);
        if (serving.isEmpty()) {
            return notFound();
        }
        try {
            repository.incrementClick(id, utcDate(now));
            metrics.increment(MetricName.BANNER_CLICKS_TOTAL);
        } catch (RuntimeException ex) {
            LOG.warn("Banner click counting failed for banner {}", id, ex);
        }
        return Result.ok(serving.orElseThrow().banner().targetUrl());
    }

    /**
     * Lists banners for administration (FR-1101, FR-1102).
     *
     * @param rawActive optional active filter
     * @param rawPage zero-based page
     * @param rawSize page size
     * @return page of admin views or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<BannerViews.BannerPage> listAdmin(String rawActive, String rawPage, String rawSize) {
        Boolean active;
        String cleanedActive = trimToNull(rawActive);
        if (cleanedActive == null) {
            active = null;
        } else if ("true".equalsIgnoreCase(cleanedActive)) {
            active = Boolean.TRUE;
        } else if ("false".equalsIgnoreCase(cleanedActive)) {
            active = Boolean.FALSE;
        } else {
            return invalidFilter("active must be true or false");
        }
        int page;
        int size;
        try {
            page = rawPage == null || rawPage.isBlank() ? 0 : Integer.parseInt(rawPage);
            size = rawSize == null || rawSize.isBlank() ? DEFAULT_PAGE_SIZE : Integer.parseInt(rawSize);
        } catch (NumberFormatException ex) {
            return invalidFilter("Pagination values must be integers");
        }
        if (page < 0 || size <= 0) {
            return invalidFilter("Pagination values are out of range");
        }
        int effectiveSize = Math.min(size, MAX_PAGE_SIZE);
        long total = repository.countAdmin(active);
        List<BannerViews.AdminBannerView> content = repository.findAdmin(active, page, effectiveSize).stream()
                .map(BannerService::adminView).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) effectiveSize);
        return Result.ok(new BannerViews.BannerPage(content, page, effectiveSize, total, totalPages));
    }

    /**
     * Creates a banner (FR-1101, RULE-1104).
     *
     * @param actor creating admin
     * @param command validated input
     * @return created admin view or a validation error
     */
    @Transactional
    public Result<BannerViews.AdminBannerView> create(CurrentUser actor, BannerCommand command) {
        List<FieldViolation> violations = validate(command);
        if (!violations.isEmpty()) {
            return validation(violations);
        }
        Instant now = clock.now();
        UUID id = repository.insert(command.title().trim(), command.mediaId(), command.altText().trim(),
                normalizeTarget(command.targetUrl()), command.slot(), activeOrDefault(command.active()),
                priorityOrDefault(command.priority()), command.maxClicks(), command.startsAt(),
                command.endsAt(), actor.id(), now);
        return repository.findById(id).map(BannerService::adminView).map(Result::ok)
                .orElseGet(() -> Result.err(ErrorCode.MARKETPLACE_INTERNAL_ERROR,
                        "The banner could not be created"));
    }

    /**
     * Replaces a banner with optimistic concurrency (FR-1101, FR-1102, AC-127).
     *
     * @param actor updating admin
     * @param id banner id
     * @param queryVersion optional version supplied as a query parameter
     * @param command validated input
     * @return updated admin view, validation, not-found or version conflict
     */
    @Transactional
    public Result<BannerViews.AdminBannerView> update(CurrentUser actor, UUID id, Integer queryVersion,
            BannerCommand command) {
        Optional<Banner> found = repository.findById(id);
        if (found.isEmpty() || found.orElseThrow().deleted()) {
            return notFound();
        }
        Banner existing = found.orElseThrow();
        List<FieldViolation> violations = validate(command);
        if (!violations.isEmpty()) {
            return validation(violations);
        }
        Integer requestedVersion = command.version() != null ? command.version() : queryVersion;
        if (requestedVersion == null) {
            return validation(List.of(new FieldViolation("version", "Version is required")));
        }
        if (existing.version() != requestedVersion) {
            return Result.err(ErrorCode.MARKETPLACE_VERSION_CONFLICT,
                    "The banner was changed in another session");
        }
        int rows = repository.update(id, command.title().trim(), command.mediaId(), command.altText().trim(),
                normalizeTarget(command.targetUrl()), command.slot(), activeOrDefault(command.active()),
                priorityOrDefault(command.priority()), command.maxClicks(), command.startsAt(),
                command.endsAt(), requestedVersion, clock.now());
        if (rows == 0) {
            return Result.err(ErrorCode.MARKETPLACE_VERSION_CONFLICT,
                    "The banner was changed in another session");
        }
        return repository.findById(id).map(BannerService::adminView).map(Result::ok)
                .orElseGet(BannerService::notFound);
    }

    /**
     * Soft-deletes a banner while keeping its statistics (FR-1102, RULE-1106, AC-125).
     *
     * @param id banner id
     * @return success or not-found
     */
    @Transactional
    public Result<Boolean> delete(UUID id) {
        Optional<Banner> found = repository.findById(id);
        if (found.isEmpty() || found.orElseThrow().deleted()) {
            return notFound();
        }
        if (repository.softDelete(id, clock.now()) == 0) {
            return notFound();
        }
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Returns zero-filled daily statistics for an inclusive UTC date range (FR-1106, AC-223).
     *
     * @param id banner id
     * @param rawFrom inclusive ISO date
     * @param rawTo inclusive ISO date
     * @return one row per day, or an invalid-filter/not-found error
     */
    @Transactional(readOnly = true)
    public Result<List<BannerViews.StatisticView>> stats(UUID id, String rawFrom, String rawTo) {
        if (repository.findById(id).isEmpty()) {
            return notFound();
        }
        LocalDate from;
        LocalDate to;
        try {
            from = parseDate(rawFrom);
            to = parseDate(rawTo);
        } catch (DateTimeParseException ex) {
            return invalidFilter("from and to must be ISO dates");
        }
        if (from == null || to == null) {
            return invalidFilter("from and to are required");
        }
        if (to.isBefore(from)) {
            return invalidFilter("from must not be after to");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_STAT_RANGE_DAYS) {
            return invalidFilter("The date range is too large");
        }
        Map<LocalDate, DailyStatistic> byDate = new HashMap<>();
        for (DailyStatistic statistic : repository.findStatistics(id, from, to)) {
            byDate.put(statistic.date(), statistic);
        }
        List<BannerViews.StatisticView> rows = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DailyStatistic statistic = byDate.get(date);
            rows.add(new BannerViews.StatisticView(date,
                    statistic == null ? 0 : statistic.impressions(),
                    statistic == null ? 0 : statistic.clicks()));
        }
        return Result.ok(rows);
    }

    private Optional<ServingBanner> servable(UUID id, Instant now) {
        return repository.findServingById(id, now).filter(candidate -> mediaReadable(candidate.storagePath()));
    }

    private List<FieldViolation> validate(BannerCommand command) {
        List<FieldViolation> violations = new ArrayList<>();
        String title = trimToNull(command.title());
        if (title == null) {
            violations.add(new FieldViolation("title", "Title is required"));
        } else if (title.length() > 120) {
            violations.add(new FieldViolation("title", "Title must be at most 120 characters"));
        }

        String altText = trimToNull(command.altText());
        if (altText == null) {
            violations.add(new FieldViolation("altText", "Alt text is required"));
        } else if (altText.length() < 5 || altText.length() > 200) {
            violations.add(new FieldViolation("altText", "Alt text must be between 5 and 200 characters"));
        }

        if (!isHttpsTarget(command.targetUrl())) {
            violations.add(new FieldViolation("targetUrl",
                    "Target must be an absolute https URL of at most 2048 characters"));
        }

        if (BannerSlot.from(command.slot()).isEmpty()) {
            violations.add(new FieldViolation("slot",
                    "Slot must be HOME_HERO, CATALOG_SIDE or LISTING_DETAIL"));
        }

        if (command.startsAt() == null) {
            violations.add(new FieldViolation("startsAt", "Start time is required"));
        }
        if (command.endsAt() == null) {
            violations.add(new FieldViolation("endsAt", "End time is required"));
        }
        if (command.startsAt() != null && command.endsAt() != null
                && !command.endsAt().isAfter(command.startsAt())) {
            violations.add(new FieldViolation("endsAt", "End time must be after the start time"));
        }

        if (command.maxClicks() != null && command.maxClicks() < 1) {
            violations.add(new FieldViolation("maxClicks", "Max clicks must be a positive integer or empty"));
        }

        validateMedia(command.mediaId(), violations);
        return violations;
    }

    private void validateMedia(UUID mediaId, List<FieldViolation> violations) {
        if (mediaId == null) {
            violations.add(new FieldViolation("mediaId", "A banner image is required"));
            return;
        }
        Optional<BannerRepository.MediaInfo> media = repository.findMedia(mediaId);
        if (media.isEmpty()) {
            violations.add(new FieldViolation("mediaId", "The banner image is not available"));
            return;
        }
        BannerRepository.MediaInfo info = media.orElseThrow();
        if (!"BANNER".equals(info.purpose()) || "DELETED".equals(info.status())
                || !mediaReadable(info.storagePath())) {
            violations.add(new FieldViolation("mediaId", "The banner image is not available"));
        }
    }

    private boolean mediaReadable(String storagePath) {
        try {
            return storage.resolve(storagePath).filter(Files::isReadable).isPresent();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String normalizeTarget(String rawTarget) {
        String target = trimToNull(rawTarget);
        if (target != null && target.regionMatches(true, 0, "https://", 0, 8)) {
            return "https://" + target.substring(8);
        }
        return target;
    }

    private static boolean isHttpsTarget(String rawTarget) {
        String target = normalizeTarget(rawTarget);
        if (target == null || target.length() > MAX_TARGET_LENGTH) {
            return false;
        }
        try {
            URI uri = new URI(target);
            return uri.isAbsolute() && "https".equals(uri.getScheme() == null ? null
                    : uri.getScheme().toLowerCase(Locale.ROOT)) && uri.getHost() != null;
        } catch (URISyntaxException ex) {
            return false;
        }
    }

    private static BannerViews.PublicBannerView publicView(Banner banner) {
        return new BannerViews.PublicBannerView(banner.id(), banner.title(), imageUrl(banner.mediaId()),
                banner.altText(), banner.targetUrl(), banner.slot().name());
    }

    private static BannerViews.AdminBannerView adminView(Banner banner) {
        return new BannerViews.AdminBannerView(banner.id(), banner.title(), banner.mediaId(),
                imageUrl(banner.mediaId()), banner.altText(), banner.targetUrl(), banner.slot().name(),
                banner.active(), banner.priority(), banner.maxClicks(), banner.startsAt(), banner.endsAt(),
                banner.createdBy(), banner.createdAt(), banner.updatedAt(), banner.deletedAt(),
                banner.deleted(), banner.version());
    }

    private static String imageUrl(UUID mediaId) {
        return "/api/v1/media/" + mediaId + "/content";
    }

    private static boolean activeOrDefault(Boolean active) {
        return active == null || active;
    }

    private static int priorityOrDefault(Integer priority) {
        return priority == null ? 100 : priority;
    }

    private static LocalDate utcDate(Instant instant) {
        return instant.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static LocalDate parseDate(String value) {
        String cleaned = trimToNull(value);
        return cleaned == null ? null : LocalDate.parse(cleaned);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private static <T> Result<T> invalidFilter(String message) {
        return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, message);
    }

    private static <T> Result<T> validation(List<FieldViolation> violations) {
        return Result.err(DomainError.validation("Request validation failed", violations));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Banner not found");
    }
}
