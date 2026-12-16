package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads one thread with its messages for a participant (FR-903, RULE-905, AC-102, AC-219).
 */
@Service
public class GetInquiry {

    private final InquiryRepository repository;

    public GetInquiry(InquiryRepository repository) {
        this.repository = repository;
    }

    /**
     * Loads a thread for a participant; non-participants receive the same not-found response as unknown ids.
     *
     * @param actor authenticated caller
     * @param threadId thread id
     * @return thread detail or not-found
     */
    @Transactional(readOnly = true)
    public Result<InquiryViews.InquiryView> execute(CurrentUser actor, UUID threadId) {
        Optional<Inquiry> found = repository.findThread(threadId);
        if (found.isEmpty() || !found.get().isParticipant(actor.id())) {
            return notFound();
        }
        Inquiry thread = found.orElseThrow();
        return Result.ok(InquiryViewAssembler.detail(thread, repository.findMessages(thread.id()), actor.id()));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Conversation not found");
    }
}
