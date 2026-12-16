package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends a plain-text message and updates thread activity in one transaction (FR-904, RULE-903, RULE-904).
 */
@Service
public class SendMessage {

    private static final int MAX_LENGTH = 2000;
    private static final Pattern HTML_TAG =
            Pattern.compile("<\\s*/?\\s*[a-zA-Z][^>]*>|<\\s*[!?][^>]*>");

    private final InquiryRepository repository;
    private final MessageRateLimiter rateLimiter;
    private final ClockPort clock;

    public SendMessage(InquiryRepository repository, MessageRateLimiter rateLimiter, ClockPort clock) {
        this.repository = repository;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Validates and stores a message for a participant.
     *
     * @param actor authenticated participant
     * @param threadId thread id
     * @param rawBody raw request body
     * @return the stored message or a business error
     */
    @Transactional
    public Result<InquiryViews.MessageView> execute(CurrentUser actor, UUID threadId, String rawBody) {
        Optional<Inquiry> found = repository.findThread(threadId);
        if (found.isEmpty() || !found.get().isParticipant(actor.id())) {
            return notFound();
        }
        Inquiry thread = found.orElseThrow();
        if (!thread.isOpen()) {
            return threadClosed();
        }
        String body = rawBody == null ? "" : rawBody.trim();
        if (body.isEmpty() || body.codePointCount(0, body.length()) > MAX_LENGTH
                || HTML_TAG.matcher(body).find()) {
            return invalidMessage();
        }
        Result<Boolean> allowed = rateLimiter.allow(threadId, actor.id());
        if (!allowed.isOk()) {
            return Result.err(allowed.failure().orElseThrow());
        }
        Instant now = clock.now();
        if (!repository.touchThread(threadId, now)) {
            return threadClosed();
        }
        UUID messageId = UUID.randomUUID();
        repository.insertMessage(messageId, threadId, actor.id(), body, now);
        return Result.ok(new InquiryViews.MessageView(messageId, actor.id(), actor.displayName(), body, now));
    }

    private static <T> Result<T> invalidMessage() {
        return Result.err(new DomainError(ErrorCode.MARKETPLACE_INVALID_MESSAGE,
                "Message must be 1-2000 characters of plain text without HTML",
                List.of(new FieldViolation("body", "must be 1-2000 characters of plain text without HTML"))));
    }

    private static <T> Result<T> threadClosed() {
        return Result.err(ErrorCode.MARKETPLACE_THREAD_CLOSED,
                "This conversation is closed. You can still read it");
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Conversation not found");
    }
}
