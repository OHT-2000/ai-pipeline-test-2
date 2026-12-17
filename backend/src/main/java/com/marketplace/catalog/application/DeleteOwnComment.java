package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.catalog.domain.ListingComment;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Soft-deletes the author's own comment; repeating the delete is idempotent (FR-1404, RULE-1403).
 */
@Service
public class DeleteOwnComment {

    private final CommentRepository repository;
    private final ClockPort clock;

    public DeleteOwnComment(CommentRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Soft-deletes a comment owned by the caller.
     *
     * @param actor authenticated caller
     * @param commentId comment id
     * @return success (also for an already deleted row) or a business error
     */
    @Transactional
    public Result<Boolean> execute(CurrentUser actor, UUID commentId) {
        if (commentId == null) {
            return notFound();
        }
        Optional<ListingComment> found = repository.findComment(commentId);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingComment comment = found.orElseThrow();
        if (!comment.authorId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_OWNER, "Only the author can delete this comment");
        }
        if (!comment.deleted()) {
            repository.softDelete(commentId, actor.id(), clock.now());
        }
        return Result.ok(Boolean.TRUE);
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Comment not found");
    }
}
