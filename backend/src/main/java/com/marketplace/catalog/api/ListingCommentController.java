package com.marketplace.catalog.api;

import com.marketplace.catalog.application.DeleteOwnComment;
import com.marketplace.catalog.application.EditOwnComment;
import com.marketplace.catalog.application.ListComments;
import com.marketplace.catalog.application.PostComment;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Listing comment endpoints from contracts/api-v1.md §15.
 *
 * <p>Reads are public; writes require a bearer token and are authorized by authorship or moderation
 * capability. Public projections never include email, phone or user ids (RULE-1408).
 */
@RestController
@RequestMapping("/api/v1")
public class ListingCommentController {

    private final ListComments listComments;
    private final PostComment postComment;
    private final EditOwnComment editOwnComment;
    private final DeleteOwnComment deleteOwnComment;
    private final ProblemDetailsFactory problems;

    public ListingCommentController(ListComments listComments, PostComment postComment,
            EditOwnComment editOwnComment, DeleteOwnComment deleteOwnComment,
            ProblemDetailsFactory problems) {
        this.listComments = listComments;
        this.postComment = postComment;
        this.editOwnComment = editOwnComment;
        this.deleteOwnComment = deleteOwnComment;
        this.problems = problems;
    }

    @GetMapping("/catalog/listings/{id}/comments")
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestParam(required = false) String page, @RequestParam(required = false) String size,
            HttpServletRequest request) {
        return ResultHttpMapper.toResponse(listComments.execute(actor, id, page, size), request, problems);
    }

    @PostMapping("/listings/{id}/comments")
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) CommentRequests.CreateCommentRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = postComment.execute(actor, id, body == null ? null : body.body());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @PatchMapping("/comments/{id}")
    public ResponseEntity<?> edit(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) CommentRequests.EditCommentRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(editOwnComment.execute(actor, id,
                body == null ? null : body.body(), body == null ? null : body.version()), request, problems);
    }

    @DeleteMapping("/comments/{id}")
    public ResponseEntity<?> delete(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = deleteOwnComment.execute(actor, id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
