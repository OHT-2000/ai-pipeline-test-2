package com.marketplace.trust.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trust.domain.AuditEntry;
import com.marketplace.trust.domain.AuditTrail;
import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.ModerationActionType;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import com.marketplace.trust.domain.Report;
import com.marketplace.trust.domain.ReportStatus;
import com.marketplace.trust.domain.ResolutionOutcome;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolving a report as ACTIONED or DISMISSED (RULE-1005, AC-163, AC-222).
 */
@Service
public class ResolveReport {

    private final ModerationRepository repository;
    private final AuditTrail audit;
    private final ClockPort clock;

    public ResolveReport(ModerationRepository repository, AuditTrail audit, ClockPort clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Resolves one open report.
     *
     * @param actor acting moderator
     * @param reportId report id
     * @param outcome wire outcome
     * @param notes optional resolution notes
     * @param correlationId request correlation id
     * @return the resolved report or a business error
     */
    @Transactional
    public Result<ModerationViews.ReportView> execute(CurrentUser actor, UUID reportId, String outcome,
            String notes, String correlationId) {
        if (reportId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Report not found");
        }
        ResolutionOutcome resolution = ResolutionOutcome.fromWire(outcome)
                .orElse(null);
        if (resolution == null) {
            return Result.err(ModerationInputs.validation("outcome", "Choose a resolution outcome"));
        }
        Optional<DomainError> notesError = ModerationInputs.notesError(notes);
        if (notesError.isPresent()) {
            return Result.err(notesError.get());
        }
        Optional<Report> found = repository.lockReport(reportId);
        if (found.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Report not found");
        }
        Report report = found.get();
        if (report.status() != ReportStatus.OPEN) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This report has already been resolved");
        }
        if (report.reporterId().equals(actor.id()) || report.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_MODERATION,
                    "You cannot moderate your own content");
        }
        Instant now = clock.now();
        String cleanedNotes = ModerationInputs.trimToNull(notes);
        if (!repository.resolveReport(reportId, ReportStatus.valueOf(resolution.name()), actor.id(),
                cleanedNotes, now)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This report has already been resolved");
        }
        repository.insertAction(new ModerationAction(UUID.randomUUID(), actor.id(), actor.displayName(),
                actorRoles(actor),
                ModerationActionType.RESOLVE_REPORT, ModerationTargetType.REPORT, reportId,
                report.reasonCode(), cleanedNotes, now));
        audit.append(new AuditEntry(actor.id(), actorRoles(actor), ModerationActionType.RESOLVE_REPORT.name(),
                ModerationTargetType.REPORT.name(), reportId, report.reasonCode().name(),
                metadata(report, resolution, cleanedNotes), correlationId, now));
        return Result.ok(ModerationViews.ReportView.of(new Report(report.id(), report.listingId(),
                report.listingTitle(), report.listingStatus(), report.sellerId(),
                report.sellerDisplayName(), report.reporterId(), report.reporterDisplayName(),
                report.reasonCode(), report.details(), ReportStatus.valueOf(resolution.name()),
                cleanedNotes, actor.id(), now, report.createdAt())));
    }

    private static Map<String, Object> metadata(Report report, ResolutionOutcome outcome, String notes) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("outcome", outcome.name());
        metadata.put("reasonCode", report.reasonCode().name());
        metadata.put("reportId", report.id().toString());
        metadata.put("listingId", report.listingId().toString());
        if (notes != null) {
            metadata.put("notes", notes);
        }
        return metadata;
    }

    private static String actorRoles(CurrentUser actor) {
        return String.join(",", actor.roles());
    }
}
