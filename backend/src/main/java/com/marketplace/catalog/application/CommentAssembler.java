package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.ListingComment;
import com.marketplace.identity.application.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Maps comment aggregates to the public projection (RULE-1408) and derives caller capabilities.
 */
final class CommentAssembler {

    static final Duration EDIT_WINDOW = Duration.ofMinutes(15);
    private static final List<String> MODERATOR_ROLES = List.of("MODERATOR", "ADMIN");

    private CommentAssembler() {
    }

    static CommentViews.CommentView view(ListingComment comment, CurrentUser actor, Instant now) {
        boolean author = actor != null && actor.id().equals(comment.authorId());
        boolean moderator = actor != null && actor.roles().stream().anyMatch(MODERATOR_ROLES::contains);
        boolean visible = !comment.deleted();
        boolean canEdit = author && visible && !now.isAfter(comment.createdAt().plus(EDIT_WINDOW));
        boolean canDelete = visible && (author || moderator);
        return new CommentViews.CommentView(comment.id(), comment.body(),
                new CommentViews.AuthorView(comment.authorDisplayName()), comment.createdAt(),
                comment.editedAt(), comment.version(), canEdit, canDelete);
    }
}
