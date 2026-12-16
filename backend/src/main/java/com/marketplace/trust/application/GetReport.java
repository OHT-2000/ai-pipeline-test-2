package com.marketplace.trust.application;

import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.ModerationRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Report review detail for the moderation UI (AC-117, contracts/api-v1.md §11).
 */
@Service
public class GetReport {

    private final ModerationRepository repository;

    public GetReport(ModerationRepository repository) {
        this.repository = repository;
    }

    /**
     * Loads one report with its listing and seller summary.
     *
     * @param reportId report id
     * @return the report or not-found
     */
    @Transactional(readOnly = true)
    public Result<ModerationViews.ReportView> execute(UUID reportId) {
        if (reportId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Report not found");
        }
        return repository.findReport(reportId)
                .map(report -> Result.ok(ModerationViews.ReportView.of(report)))
                .orElseGet(() -> Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Report not found"));
    }
}
