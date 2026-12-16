package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.communication.domain.ListingInquiryInfo;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opens an inquiry thread or returns the existing one (FR-901, RULE-901, AC-100).
 */
@Service
public class OpenInquiry {

    private static final Set<String> REACHABLE_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");

    private final InquiryRepository repository;
    private final ClockPort clock;

    public OpenInquiry(InquiryRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Opens the thread for a listing and the authenticated buyer.
     *
     * @param actor authenticated caller
     * @param listingId listing to ask about
     * @return the existing or new thread
     */
    @Transactional
    public Result<InquiryViews.InquiryView> execute(CurrentUser actor, UUID listingId) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "listingId is required");
        }
        Optional<ListingInquiryInfo> found = repository.findListing(listingId);
        if (found.isEmpty() || "SUSPENDED".equals(found.get().status())) {
            return notFound();
        }
        ListingInquiryInfo listing = found.orElseThrow();
        if (listing.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_PURCHASE,
                    "You cannot open an inquiry on your own listing");
        }
        if (!REACHABLE_STATUSES.contains(listing.status())) {
            return notFound();
        }
        Optional<Inquiry> existing = repository.findThread(listingId, actor.id());
        if (existing.isPresent()) {
            return detail(existing.orElseThrow(), actor.id());
        }
        UUID created = repository.insertThread(listingId, actor.id(), listing.sellerId(), clock.now())
                .orElse(null);
        if (created == null) {
            return repository.findThread(listingId, actor.id())
                    .map(thread -> detail(thread, actor.id()))
                    .orElseGet(OpenInquiry::notFound);
        }
        return repository.findThread(created)
                .map(thread -> detail(thread, actor.id()))
                .orElseGet(OpenInquiry::notFound);
    }

    private Result<InquiryViews.InquiryView> detail(Inquiry thread, UUID viewerId) {
        return Result.ok(InquiryViewAssembler.detail(thread, repository.findMessages(thread.id()), viewerId));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
    }
}
