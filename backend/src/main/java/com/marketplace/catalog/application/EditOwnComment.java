package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.catalog.domain.ListingComment;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Edits the author's own visible comment inside the 15-minute window (FR-1409, RULE-1403, RULE-508).
 */
@Service
public class EditOwnComment {

    private final CommentRepository repository;
    private final ClockPort clock;

    public EditOwnComment(CommentRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Applies an optimistic edit.
     *
     * @param actor authenticated caller
     * @param commentId comment id
     * @param rawBody replacement body
     * @param version expected version
     * @return the updated comment or a business error
     */
    @Transactional
    public Result<CommentViews.CommentView> execute(CurrentUser actor, UUID commentId, String rawBody,
            Integer version) {
        if (commentId == null) {
            return notFound();
        }
        Optional<ListingComment> found = repository.findComment(commentId);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingComment comment = found.orElseThrow();
        if (!comment.authorId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_OWNER, "Only the author can edit this comment");
        }
        Instant now = clock.now();
        if (comment.deleted() || now.isAfter(comment.createdAt().plus(CommentAssembler.EDIT_WINDOW))) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This comment can no longer be edited");
        }
        if (version == null || version != comment.version()) {
            return versionConflict();
        }
        Optional<DomainError> bodyError = CommentInputs.bodyError(rawBody);
        if (bodyError.isPresent()) {
            return Result.err(bodyError.get());
        }
        if (!repository.updateBody(commentId, version, CommentInputs.body(rawBody), now)) {
            return versionConflict();
        }
        ListingComment updated = new ListingComment(comment.id(), comment.listingId(), comment.authorId(),
                comment.authorDisplayName(), CommentInputs.body(rawBody), comment.createdAt(), now,
                comment.version() + 1, comment.deletedAt(), comment.deletedBy());
        return Result.ok(CommentAssembler.view(updated, actor, now));
    }

    private static <T> Result<T> versionConflict() {
        return Result.err(ErrorCode.MARKETPLACE_VERSION_CONFLICT,
                "This comment was changed in another session. Reload and try again");
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Comment not found");
    }
}
