package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.AuditEntry;
import com.marketplace.trust.domain.AuditTrail;
import com.marketplace.trust.domain.CommentTarget;
import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.ModerationActionType;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moderator soft-delete of a comment with a required reason and immutable audit (FR-1405, RULE-1404).
 */
@Service
public class DeleteComment {

    private final ModerationRepository repository;
    private final AuditTrail audit;
    private final ClockPort clock;

    public DeleteComment(ModerationRepository repository, AuditTrail audit, ClockPort clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Soft-deletes any comment the moderator does not own.
     *
     * @param actor acting moderator
     * @param commentId comment id
     * @param reasonCode wire reason code
     * @param notes optional notes
     * @param correlationId request correlation id
     * @return the deletion result or a business error
     */
    @Transactional
    public Result<ModerationViews.CommentDeletedView> execute(CurrentUser actor, UUID commentId,
            String reasonCode, String notes, String correlationId) {
        if (commentId == null) {
            return notFound();
        }
        ModerationInputs.ReasonChoice reason = ModerationInputs.reasonCode(reasonCode);
        if (reason.failed()) {
            return Result.err(reason.error());
        }
        Optional<DomainError> notesError = ModerationInputs.notesError(notes);
        if (notesError.isPresent()) {
            return Result.err(notesError.get());
        }
        Optional<CommentTarget> found = repository.findComment(commentId);
        if (found.isEmpty()) {
            return notFound();
        }
        CommentTarget comment = found.orElseThrow();
        if (comment.authorId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_MODERATION,
                    "You cannot moderate your own comment");
        }
        if (comment.deletedAt() != null) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This comment is already deleted");
        }
        Instant now = clock.now();
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        String reasonValue = reason.value().name();
        if (!repository.softDeleteComment(commentId, actor.id(), now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This comment is already deleted");
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                ModerationActionType.DELETE_COMMENT, ModerationTargetType.COMMENT, commentId,
                reason.value(), cleanedNotes, now));
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("reasonCode", reasonValue);
        metadata.put("commentId", commentId.toString());
        metadata.put("listingId", comment.listingId().toString());
        if (cleanedNotes != null) {
            metadata.put("notes", cleanedNotes);
        }
        audit.append(new AuditEntry(actor.id(), String.join(",", actor.roles()),
                ModerationActionType.DELETE_COMMENT.name(), ModerationTargetType.COMMENT.name(),
                commentId, reasonValue, metadata, correlationId, now));
        return Result.ok(new ModerationViews.CommentDeletedView(commentId, now));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Comment not found");
    }
}
