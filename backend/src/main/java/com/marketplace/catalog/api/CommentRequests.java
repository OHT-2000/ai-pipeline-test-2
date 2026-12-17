package com.marketplace.catalog.api;

/**
 * Request bodies for the listing comment endpoints (contracts/api-v1.md §15).
 */
public final class CommentRequests {

    private CommentRequests() {
    }

    public record CreateCommentRequest(String body) {
    }

    public record EditCommentRequest(String body, Integer version) {
    }
}
