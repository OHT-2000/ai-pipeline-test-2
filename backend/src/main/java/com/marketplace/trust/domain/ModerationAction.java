package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One immutable moderation action (DB-020).
 *
 * @param id action id
 * @param actorId acting moderator
 * @param actorDisplayName acting moderator display name
 * @param actorRoles acting moderator roles
 * @param action action type
 * @param targetType target type
 * @param targetId target id
 * @param reasonCode optional reason code
 * @param notes optional notes
 * @param createdAt action instant
 */
public record ModerationAction(UUID id, UUID actorId, String actorDisplayName, String actorRoles,
        ModerationActionType action, ModerationTargetType targetType, UUID targetId, ReasonCode reasonCode,
        String notes, Instant createdAt) {
}
