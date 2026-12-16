package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes a thread for the seller only; the history stays readable (FR-905, RULE-904, AC-104).
 */
@Service
public class CloseInquiry {

    private final InquiryRepository repository;
    private final ClockPort clock;

    public CloseInquiry(InquiryRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Closes an open thread.
     *
     * @param actor authenticated caller
     * @param threadId thread id
     * @return the closed thread or a business error
     */
    @Transactional
    public Result<InquiryViews.InquiryView> execute(CurrentUser actor, UUID threadId) {
        Optional<Inquiry> found = repository.findThread(threadId);
        if (found.isEmpty() || !found.get().isParticipant(actor.id())) {
            return notFound();
        }
        Inquiry thread = found.orElseThrow();
        if (!thread.isSeller(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_FORBIDDEN,
                    "Only the seller can close this conversation");
        }
        if (!thread.isOpen()) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This conversation is already closed");
        }
        if (!repository.closeThread(threadId, clock.now())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This conversation is already closed");
        }
        return repository.findThread(threadId)
                .map(closed -> Result.ok(InquiryViewAssembler.detail(closed,
                        repository.findMessages(closed.id()), actor.id())))
                .orElseGet(CloseInquiry::notFound);
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Conversation not found");
    }
}
