package com.marketplace.trust.application;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.ModerationRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moderation queue and resolved report list (FR-1002, AC-163).
 */
@Service
public class ListReports {

    private static final Set<String> STATUSES = Set.of("OPEN", "ACTIONED", "DISMISSED");

    private final ModerationRepository repository;

    public ListReports(ModerationRepository repository) {
        this.repository = repository;
    }

    /**
     * Lists reports for the queue.
     *
     * @param status wire status filter, OPEN by default
     * @param page raw zero-based page
     * @param size raw page size
     * @return page of reports or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<ModerationPage<ModerationViews.ReportView>> execute(String status, String reportId,
            String page, String size) {
        String cleanedId = ModerationInputs.trimToNull(reportId);
        if (cleanedId != null) {
            UUID id;
            try {
                id = UUID.fromString(cleanedId);
            } catch (IllegalArgumentException ex) {
                return Result.err(ModerationInputs.invalidFilter("id must be a UUID"));
            }
            return repository.findReport(id)
                    .map(report -> Result.ok(new ModerationPage<>(
                            List.of(ModerationViews.ReportView.of(report)), 0, 1, 1, 1)))
                    .orElseGet(() -> Result.ok(new ModerationPage<>(List.of(), 0, 1, 0, 0)));
        }
        String cleaned = ModerationInputs.trimToNull(status);
        String resolvedStatus = cleaned == null ? "OPEN" : cleaned;
        if (!STATUSES.contains(resolvedStatus)) {
            return Result.err(ModerationInputs.invalidFilter("Unknown report status"));
        }
        Optional<DomainError> pageError = ModerationInputs.pageError(page, size);
        if (pageError.isPresent()) {
            return Result.err(pageError.get());
        }
        int pageNumber = ModerationInputs.page(page);
        int pageSize = ModerationInputs.size(size);
        long total = repository.countReports(resolvedStatus);
        List<ModerationViews.ReportView> content = repository
                .findReports(resolvedStatus, pageSize, pageNumber * pageSize).stream()
                .map(ModerationViews.ReportView::of).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new ModerationPage<>(content, pageNumber, pageSize, total, totalPages));
    }
}
