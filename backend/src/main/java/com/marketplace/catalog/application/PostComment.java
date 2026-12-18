package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.catalog.domain.ListingComment;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts a plain-text comment on a visible listing (FR-1402, FR-1403, FR-1407, RULE-1401, RULE-1406).
 */
@Service
public class PostComment {

    private final CommentRepository repository;
    private final CommentRateLimiter rateLimiter;
    private final ClockPort clock;
    private final MetricRecorder metrics;

    public PostComment(CommentRepository repository, CommentRateLimiter rateLimiter, ClockPort clock,
            MetricRecorder metrics) {
        this.repository = repository;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Validates and stores a comment for an active user.
     *
     * @param actor authenticated author
     * @param listingId listing id
     * @param rawBody raw request body
     * @return the stored comment or a business error
     */
    @Transactional
    public Result<CommentViews.CommentView> execute(CurrentUser actor, UUID listingId, String rawBody) {
        if (actor.status() == AccountStatus.SUSPENDED) {
            return Result.err(ErrorCode.MARKETPLACE_ACCOUNT_SUSPENDED,
                    "This account is suspended and cannot post comments");
        }
        if (actor.status() != AccountStatus.ACTIVE) {
            return Result.err(ErrorCode.MARKETPLACE_ACCOUNT_PENDING_DELETION,
                    "This account cannot post comments while deletion is pending");
        }
        if (listingId == null) {
            return notFound();
        }
        Optional<String> status = repository.findListingStatus(listingId);
        if (status.isEmpty() || !CommentInputs.publicListing(status.get())) {
            return notFound();
        }
        Optional<DomainError> bodyError = CommentInputs.bodyError(rawBody);
        if (bodyError.isPresent()) {
            return Result.err(bodyError.get());
        }
        Result<Boolean> allowed = rateLimiter.allow(actor.id());
        if (!allowed.isOk()) {
            return Result.err(allowed.failure().orElseThrow());
        }
        Instant now = clock.now();
        ListingComment comment = new ListingComment(UUID.randomUUID(), listingId, actor.id(),
                actor.displayName(), CommentInputs.body(rawBody), now, null, 0, null, null);
        repository.insert(comment);
        metrics.increment(MetricName.COMMENTS_TOTAL);
        return Result.ok(CommentAssembler.view(comment, actor, now));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
    }
}
