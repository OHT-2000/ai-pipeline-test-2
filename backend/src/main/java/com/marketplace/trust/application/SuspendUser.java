package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.IdentityRepository;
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
import com.marketplace.trust.domain.UserTarget;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suspending an account with its cascade (FR-1005, RULE-1003, RULE-404, AC-114, AC-204, AC-221).
 */
@Service
public class SuspendUser {

    private static final String ACTIVE = "ACTIVE";
    private static final String SUSPENDED = "SUSPENDED";

    private final ModerationRepository repository;
    private final IdentityRepository identities;
    private final AuditTrail audit;
    private final ClockPort clock;

    public SuspendUser(ModerationRepository repository, IdentityRepository identities, AuditTrail audit,
            ClockPort clock) {
        this.repository = repository;
        this.identities = identities;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Suspends an account, revokes its sessions and hides its listings.
     *
     * @param actor acting moderator
     * @param userId target account
     * @param reasonCode wire reason code
     * @param notes optional notes
     * @param correlationId request correlation id
     * @return the new account status or a business error
     */
    @Transactional
    public Result<ModerationViews.UserStatusView> execute(CurrentUser actor, UUID userId, String reasonCode,
            String notes, String correlationId) {
        if (userId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Account not found");
        }
        ModerationInputs.ReasonChoice reason = ModerationInputs.reasonCode(reasonCode);
        if (reason.failed()) {
            return Result.err(reason.error());
        }
        Optional<DomainError> notesError = ModerationInputs.notesError(notes);
        if (notesError.isPresent()) {
            return Result.err(notesError.get());
        }
        Optional<UserTarget> found = repository.lockUser(userId);
        if (found.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Account not found");
        }
        UserTarget target = found.get();
        Optional<DomainError> forbidden = forbiddenTarget(actor, target);
        if (forbidden.isPresent()) {
            return Result.err(forbidden.get());
        }
        if (!ACTIVE.equals(target.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only an active account can be suspended");
        }
        Instant now = clock.now();
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        String reasonValue = reason.value().name();
        if (!repository.suspendUser(userId, now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only an active account can be suspended");
        }
        identities.revokeAllRefreshTokens(userId, now);
        List<UUID> hiddenListings = new java.util.ArrayList<>();
        for (UUID listingId : repository.activeListings(userId)) {
            Optional<ListingTarget> listing = repository.lockListing(listingId);
            if (listing.isPresent() && "ACTIVE".equals(listing.get().status())
                    && repository.suspendListing(listingId, reasonValue, now)) {
                if ("SCHEDULED".equals(listing.get().auctionStatus())
                        || "OPEN".equals(listing.get().auctionStatus())) {
                    repository.cancelAuction(listingId, now);
                    repository.markActiveBidsLost(listingId);
                }
                hiddenListings.add(listingId);
            }
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                ModerationActionType.SUSPEND_USER, ModerationTargetType.USER, userId, reason.value(),
                cleanedNotes, now));
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reasonCode", reasonValue);
        metadata.put("hiddenListingCount", hiddenListings.size());
        metadata.put("sessionsRevoked", true);
        if (cleanedNotes != null) {
            metadata.put("notes", cleanedNotes);
        }
        audit.append(new AuditEntry(actor.id(), actorRoles(actor), ModerationActionType.SUSPEND_USER.name(),
                ModerationTargetType.USER.name(), userId, reasonValue, metadata, correlationId, now));
        return Result.ok(new ModerationViews.UserStatusView(userId, SUSPENDED));
    }

    private static Optional<DomainError> forbiddenTarget(CurrentUser actor, UserTarget target) {
        if (target.id().equals(actor.id())) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN_TARGET,
                    "You cannot suspend your own account"));
        }
        if (target.hasRole("ADMIN")) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN_TARGET,
                    "An administrator account cannot be suspended"));
        }
        if (target.hasRole("MODERATOR") && !actor.roles().contains("ADMIN")) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN_TARGET,
                    "Only an administrator can suspend a moderator"));
        }
        return Optional.empty();
    }

    private static String actorRoles(CurrentUser actor) {
        return String.join(",", actor.roles());
    }
}
