package com.marketplace.trust.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One append-only audit row written in the same transaction as a moderation action (RULE-1004).
 *
 * @param actorId acting moderator
 * @param actorRoles acting moderator roles
 * @param action audit action name
 * @param targetType target type
 * @param targetId target id
 * @param reasonCode optional reason code
 * @param metadata structured context such as notes, outcome and affected ids
 * @param correlationId request correlation id
 * @param createdAt audit instant
 */
public record AuditEntry(UUID actorId, String actorRoles, String action, String targetType, UUID targetId,
        String reasonCode, Map<String, Object> metadata, String correlationId, Instant createdAt) {

    public AuditEntry {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
