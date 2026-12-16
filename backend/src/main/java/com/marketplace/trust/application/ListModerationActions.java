package com.marketplace.trust.application;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moderation action history, newest first and filterable by target (FR-1009, AC-190).
 */
@Service
public class ListModerationActions {

    private final ModerationRepository repository;

    public ListModerationActions(ModerationRepository repository) {
        this.repository = repository;
    }

    /**
     * Lists moderation actions.
     *
     * @param targetType raw target type filter
     * @param targetId raw target id filter
     * @param page raw zero-based page
     * @param size raw page size
     * @return page of actions or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<ModerationPage<ModerationViews.ModerationActionView>> execute(String targetType,
            String targetId, String page, String size) {
        ModerationTargetType type = null;
        String cleanedType = ModerationInputs.trimToNull(targetType);
        if (cleanedType != null) {
            Optional<ModerationTargetType> parsed = ModerationTargetType.fromWire(cleanedType);
            if (parsed.isEmpty()) {
                return Result.err(ModerationInputs.invalidFilter("Unknown target type"));
            }
            type = parsed.get();
        }
        UUID id;
        try {
            id = parseTargetId(targetId);
        } catch (IllegalArgumentException ex) {
            return Result.err(ModerationInputs.invalidFilter("targetId must be a UUID"));
        }
        Optional<DomainError> pageError = ModerationInputs.pageError(page, size);
        if (pageError.isPresent()) {
            return Result.err(pageError.get());
        }
        int pageNumber = ModerationInputs.page(page);
        int pageSize = ModerationInputs.size(size);
        long total = repository.countActions(type, id);
        List<ModerationViews.ModerationActionView> content = repository
                .findActions(type, id, pageSize, pageNumber * pageSize).stream()
                .map(ModerationViews.ModerationActionView::of).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new ModerationPage<>(content, pageNumber, pageSize, total, totalPages));
    }

    private static UUID parseTargetId(String value) {
        String cleaned = ModerationInputs.trimToNull(value);
        return cleaned == null ? null : UUID.fromString(cleaned);
    }
}
