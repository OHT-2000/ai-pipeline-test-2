package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists the caller's threads by role, newest activity first (FR-902, AC-164, AC-220).
 */
@Service
public class ListInquiries {

    private static final int MAX_SIZE = 100;

    private final InquiryRepository repository;

    public ListInquiries(InquiryRepository repository) {
        this.repository = repository;
    }

    /**
     * Lists threads where the caller is buyer or seller.
     *
     * @param actor authenticated caller
     * @param role buyer or seller
     * @param page zero-based page
     * @param size page size
     * @return page of summaries or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<InquiryPage<InquiryViews.InquirySummary>> execute(CurrentUser actor, String role, int page,
            int size) {
        String cleanedRole = role == null || role.isBlank() ? "buyer" : role.trim();
        if (!cleanedRole.equals("buyer") && !cleanedRole.equals("seller")) {
            return invalidFilter("role must be buyer or seller");
        }
        if (page < 0 || size <= 0) {
            return invalidFilter("Pagination values are out of range");
        }
        int pageSize = Math.min(size, MAX_SIZE);
        if (page > Integer.MAX_VALUE / pageSize) {
            return invalidFilter("Pagination values are out of range");
        }
        boolean seller = cleanedRole.equals("seller");
        long total = repository.countThreads(actor.id(), seller);
        List<InquiryViews.InquirySummary> content = repository
                .listThreads(actor.id(), seller, pageSize, page * pageSize).stream()
                .map(thread -> summary(thread, actor.id()))
                .toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new InquiryPage<>(content, page, pageSize, total, totalPages));
    }

    private static InquiryViews.InquirySummary summary(Inquiry thread, UUID viewerId) {
        return InquiryViewAssembler.summary(thread, viewerId);
    }

    private static <T> Result<T> invalidFilter(String message) {
        return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, message);
    }
}
