package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.AuditEntry;
import com.marketplace.trust.domain.AuditTrail;
import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.ModerationActionType;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import com.marketplace.trust.domain.UserTarget;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unsuspending an account (FR-1006, RULE-1007, AC-116). Sessions stay revoked, so the user must sign in
 * again; listings are not restored automatically.
 */
@Service
public class UnsuspendUser {

    private final ModerationRepository repository;
    private final AuditTrail audit;
    private final ClockPort clock;

    public UnsuspendUser(ModerationRepository repository, AuditTrail audit, ClockPort clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Returns a suspended account to ACTIVE.
     *
     * @param actor acting moderator
     * @param userId target account
     * @param notes optional notes
     * @param correlationId request correlation id
     * @return the new account status or a business error
     */
    @Transactional
    public Result<ModerationViews.UserStatusView> execute(CurrentUser actor, UUID userId, String notes,
            String correlationId) {
        if (userId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Account not found");
        }
        Optional<DomainError> notesError = ModerationInputs.notesError(notes);
        if (notesError.isPresent()) {
            return Result.err(notesError.get());
        }
        Optional<UserTarget> found = repository.lockUser(userId);
        if (found.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Account not found");
        }
        if (!"SUSPENDED".equals(found.get().status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only a suspended account can be unsuspended");
        }
        Instant now = clock.now();
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        if (!repository.unsuspendUser(userId, now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only a suspended account can be unsuspended");
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                actorRoles(actor),
                ModerationActionType.UNSUSPEND_USER, ModerationTargetType.USER, userId,
                com.marketplace.trust.domain.ReasonCode.OTHER, cleanedNotes,
                now));
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("restoredStatus", "ACTIVE");
        metadata.put("sessionsRevoked", true);
        if (cleanedNotes != null) {
            metadata.put("notes", cleanedNotes);
        }
        audit.append(new AuditEntry(actor.id(), actorRoles(actor), ModerationActionType.UNSUSPEND_USER.name(),
                ModerationTargetType.USER.name(), userId, "OTHER", metadata, correlationId, now));
        return Result.ok(new ModerationViews.UserStatusView(userId, "ACTIVE"));
    }

    private static String actorRoles(CurrentUser actor) {
        return String.join(",", actor.roles());
    }
}
