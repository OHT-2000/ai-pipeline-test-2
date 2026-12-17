package com.marketplace.insight.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Read-only audit row returned to administrators (FR-1205, AC-135).
 *
 * <p>Deliberately excludes metadata and any identity beyond the pseudonymous actor id so the response
 * cannot contain an email, display name or free-text note (RULE-1201).
 *
 * @param id audit row id
 * @param time creation instant
 * @param actorId pseudonymous acting account id
 * @param actorRoles acting roles snapshot
 * @param action audit action name
 * @param targetType target type
 * @param targetId target id
 * @param reasonCode optional reason code
 * @param correlationId request correlation id
 */
public record AuditEntryView(long id, Instant time, UUID actorId, String actorRoles, String action,
        String targetType, UUID targetId, String reasonCode, String correlationId) {
}
