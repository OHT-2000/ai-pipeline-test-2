package com.marketplace.communication.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One inquiry message (DB-018).
 *
 * @param id message id
 * @param threadId owning thread
 * @param senderId sender account
 * @param senderDisplayName sender display name, never contact data
 * @param body plain-text body
 * @param createdAt creation instant
 */
public record Message(UUID id, UUID threadId, UUID senderId, String senderDisplayName, String body,
        Instant createdAt) {
}
