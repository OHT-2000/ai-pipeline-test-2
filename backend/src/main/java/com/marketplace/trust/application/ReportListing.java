package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.ListingTarget;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ReasonCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reporting a listing (FR-1001, RULE-1001, AC-110, AC-111).
 */
@Service
public class ReportListing {

    private static final Set<String> REPORTABLE_STATUSES = Set.of("ACTIVE");
    private static final Duration WINDOW = Duration.ofHours(24);

    private final ModerationRepository repository;
    private final ClockPort clock;
    private final int reportsPerDay;

    public ReportListing(ModerationRepository repository, ClockPort clock,
            @Value("${marketplace.moderation.reports-per-day:10}") int reportsPerDay) {
        this.repository = repository;
        this.clock = clock;
        this.reportsPerDay = reportsPerDay;
    }

    /**
     * Creates an open report for an active listing.
     *
     * @param actor authenticated reporter
     * @param listingId reported listing
     * @param reasonCode wire reason code
     * @param details optional details
     * @return the created report or a business error
     */
    @Transactional
    public Result<ModerationViews.ReportCreatedView> execute(CurrentUser actor, UUID listingId,
            String reasonCode, String details) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        ModerationInputs.ReasonChoice reason = ModerationInputs.reasonCode(reasonCode);
        if (reason.failed()) {
            return Result.err(reason.error());
        }
        Optional<DomainError> detailsError = ModerationInputs.detailsError(details);
        if (detailsError.isPresent()) {
            return Result.err(detailsError.get());
        }
        Optional<ListingTarget> found = repository.findListing(listingId);
        if (found.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        ListingTarget listing = found.get();
        if (listing.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_MODERATION,
                    "You cannot report your own listing");
        }
        if (!REPORTABLE_STATUSES.contains(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        if (repository.hasOpenReport(listingId, actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_DUPLICATE_REPORT,
                    "You already reported this listing");
        }
        Instant now = clock.now();
        Optional<DomainError> limited = rateLimit(actor.id(), now);
        if (limited.isPresent()) {
            return Result.err(limited.get());
        }
        ReasonCode reasonValue = reason.value();
        Optional<UUID> id = repository.insertReport(listingId, actor.id(), reasonValue,
                ModerationInputs.trimToNull(details), now);
        if (id.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_DUPLICATE_REPORT,
                    "You already reported this listing");
        }
        return Result.ok(new ModerationViews.ReportCreatedView(id.get(), "OPEN", now));
    }

    private Optional<DomainError> rateLimit(UUID reporterId, Instant now) {
        Instant since = now.minus(WINDOW);
        if (repository.countReportsByReporterSince(reporterId, since) < reportsPerDay) {
            return Optional.empty();
        }
        long retryAfter = repository.earliestReportSince(reporterId, since)
                .map(earliest -> Math.max(1L, Duration.between(now, earliest.plus(WINDOW)).toSeconds() + 1L))
                .orElse(WINDOW.toSeconds());
        return Optional.of(new DomainError(ErrorCode.MARKETPLACE_RATE_LIMITED,
                "You have reached the report limit for today", java.util.List.of(),
                Map.of("retryAfterSeconds", retryAfter)));
    }
}
