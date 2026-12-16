package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.AuditEntry;
import com.marketplace.trust.domain.AuditTrail;
import com.marketplace.trust.domain.ListingTarget;
import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.ModerationActionType;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hiding a listing with a reason (FR-1003, RULE-1002, AC-112, AC-113).
 */
@Service
public class HideListing {

    private static final Set<String> HIDEABLE_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");
    private static final Set<String> CANCELLABLE_AUCTION_STATUSES = Set.of("SCHEDULED", "OPEN");

    private final ModerationRepository repository;
    private final AuditTrail audit;
    private final ClockPort clock;

    public HideListing(ModerationRepository repository, AuditTrail audit, ClockPort clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Suspends a listing and cancels its open auction without a winner.
     *
     * @param actor acting moderator
     * @param listingId listing id
     * @param reasonCode wire reason code
     * @param notes optional notes
     * @param correlationId request correlation id
     * @return the new listing status or a business error
     */
    @Transactional
    public Result<ModerationViews.ListingStatusView> execute(CurrentUser actor, UUID listingId,
            String reasonCode, String notes, String correlationId) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        ModerationInputs.ReasonChoice reason = ModerationInputs.reasonCode(reasonCode);
        if (reason.failed()) {
            return Result.err(reason.error());
        }
        Optional<DomainError> notesError = ModerationInputs.notesError(notes);
        if (notesError.isPresent()) {
            return Result.err(notesError.get());
        }
        Optional<ListingTarget> found = repository.lockListing(listingId);
        if (found.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        ListingTarget listing = found.get();
        if (listing.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_MODERATION,
                    "You cannot moderate your own listing");
        }
        if (!HIDEABLE_STATUSES.contains(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This listing cannot be hidden in its current state");
        }
        Instant now = clock.now();
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        String reasonValue = reason.value().name();
        if (!repository.suspendListing(listingId, reasonValue, now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This listing cannot be hidden in its current state");
        }
        boolean auctionCancelled = listing.hasAuction()
                && CANCELLABLE_AUCTION_STATUSES.contains(listing.auctionStatus());
        if (auctionCancelled) {
            repository.cancelAuction(listingId, now);
            repository.markActiveBidsLost(listingId);
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                actorRoles(actor),
                ModerationActionType.HIDE_LISTING, ModerationTargetType.LISTING, listingId,
                reason.value(), cleanedNotes, now));
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reasonCode", reasonValue);
        metadata.put("previousStatus", listing.status());
        metadata.put("auctionCancelled", auctionCancelled);
        if (cleanedNotes != null) {
            metadata.put("notes", cleanedNotes);
        }
        audit.append(new AuditEntry(actor.id(), actorRoles(actor), ModerationActionType.HIDE_LISTING.name(),
                ModerationTargetType.LISTING.name(), listingId, reasonValue, metadata, correlationId, now));
        return Result.ok(new ModerationViews.ListingStatusView(listingId, "SUSPENDED"));
    }

    private static String actorRoles(CurrentUser actor) {
        return String.join(",", actor.roles());
    }
}
