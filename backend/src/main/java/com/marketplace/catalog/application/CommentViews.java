package com.marketplace.catalog.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Public comment payloads from contracts/api-v1.md §15. They never carry email, phone or user ids.
 */
public final class CommentViews {

    private CommentViews() {
    }

    public record AuthorView(String displayName) {
    }

    public record CommentView(UUID id, String body, AuthorView author, Instant createdAt, Instant editedAt,
            int version, boolean canEdit, boolean canDelete) {
    }
}
