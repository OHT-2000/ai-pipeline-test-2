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
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Restoring a hidden listing (FR-1004, RULE-1007, AC-116).
 */
@Service
public class RestoreListing {

    private final ModerationRepository repository;
    private final AuditTrail audit;
    private final ClockPort clock;

    public RestoreListing(ModerationRepository repository, AuditTrail audit, ClockPort clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Restores a suspended listing to ACTIVE, SOLD or EXPIRED depending on its history and window.
     *
     * @param actor acting moderator
     * @param listingId listing id
     * @param notes optional notes
     * @param correlationId request correlation id
     * @return the restored status or a business error
     */
    @Transactional
    public Result<ModerationViews.ListingStatusView> execute(CurrentUser actor, UUID listingId, String notes,
            String correlationId) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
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
        if (!"SUSPENDED".equals(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only a suspended listing can be restored");
        }
        Instant now = clock.now();
        String targetStatus = restoredStatus(listing, now);
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        if (!repository.restoreListing(listingId, targetStatus, now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only a suspended listing can be restored");
        }
        boolean auctionReopened = false;
        if ("ACTIVE".equals(targetStatus) && listing.hasAuction() && "CANCELLED".equals(listing.auctionStatus())) {
            String auctionStatus = listing.reopenedAuctionStatusAt(now);
            auctionReopened = !"CANCELLED".equals(auctionStatus)
                    && repository.reopenAuction(listingId, auctionStatus, now);
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                actorRoles(actor),
                ModerationActionType.RESTORE_LISTING, ModerationTargetType.LISTING, listingId,
                com.marketplace.trust.domain.ReasonCode.OTHER,
                cleanedNotes, now));
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("restoredStatus", targetStatus);
        metadata.put("auctionReopened", auctionReopened);
        if (cleanedNotes != null) {
            metadata.put("notes", cleanedNotes);
        }
        audit.append(new AuditEntry(actor.id(), actorRoles(actor), ModerationActionType.RESTORE_LISTING.name(),
                ModerationTargetType.LISTING.name(), listingId, "OTHER", metadata, correlationId, now));
        return Result.ok(new ModerationViews.ListingStatusView(listingId, targetStatus));
    }

    private static String restoredStatus(ListingTarget listing, Instant now) {
        if (listing.soldAt() != null) {
            return "SOLD";
        }
        if (listing.expiredAt() != null) {
            return "EXPIRED";
        }
        if (listing.hasAuction()) {
            return listing.auctionWindowOpenAt(now) ? "ACTIVE" : "EXPIRED";
        }
        return "ACTIVE";
    }

    private static String actorRoles(CurrentUser actor) {
        return String.join(",", actor.roles());
    }
}
