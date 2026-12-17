package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.catalog.domain.ListingComment;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the public comment thread of a visible listing (FR-1401, FR-1406, RULE-1402).
 */
@Service
public class ListComments {

    private final CommentRepository repository;
    private final ClockPort clock;

    public ListComments(CommentRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Lists visible comments newest first.
     *
     * @param actor optional caller used only for capability flags
     * @param listingId listing id
     * @param page raw zero-based page
     * @param size raw page size
     * @return a page of comments or a business error
     */
    @Transactional(readOnly = true)
    public Result<CommentPage<CommentViews.CommentView>> execute(CurrentUser actor, UUID listingId,
            String page, String size) {
        Optional<DomainError> pageError = CommentInputs.pageError(page, size);
        if (pageError.isPresent()) {
            return Result.err(pageError.get());
        }
        if (listingId == null) {
            return notFound();
        }
        Optional<String> status = repository.findListingStatus(listingId);
        if (status.isEmpty() || !CommentInputs.publicListing(status.get())) {
            return notFound();
        }
        int pageNumber = CommentInputs.page(page);
        int pageSize = CommentInputs.size(size);
        long total = repository.countVisible(listingId);
        List<ListingComment> rows = repository.findVisible(listingId, pageSize,
                (long) pageNumber * pageSize);
        Instant now = clock.now();
        List<CommentViews.CommentView> content = rows.stream()
                .map(row -> CommentAssembler.view(row, actor, now)).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new CommentPage<>(content, pageNumber, pageSize, total, totalPages));
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
    }
}
