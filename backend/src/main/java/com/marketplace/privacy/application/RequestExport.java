package com.marketplace.privacy.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.api.PrivacyViews;
import com.marketplace.privacy.domain.ExportArchive;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestStatus;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Creates one export request and its ZIP archive (FR-1303, RULE-1302, AC-140, AC-229).
 */
@Service
public class RequestExport {

    private final PrivacyRepository repository;
    private final ExportAssembler assembler;
    private final ExportArchive archive;
    private final ClockPort clock;
    private final ObjectMapper objectMapper;
    private final int throttleHours;
    private final int linkTtlHours;

    public RequestExport(PrivacyRepository repository, ExportAssembler assembler, ExportArchive archive,
            ClockPort clock, ObjectMapper objectMapper,
            @Value("${marketplace.privacy.export-throttle-hours:24}") int throttleHours,
            @Value("${marketplace.privacy.export-link-ttl-hours:24}") int linkTtlHours) {
        this.repository = repository;
        this.assembler = assembler;
        this.archive = archive;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.throttleHours = Math.max(1, throttleHours);
        this.linkTtlHours = Math.max(1, linkTtlHours);
    }

    /**
     * Requests an export and stores the archive under the local media volume.
     *
     * @param actor authenticated owner
     * @param requestedUserId optional subject id from the body
     * @return the accepted request or a business error
     */
    @Transactional
    public Result<PrivacyViews.ExportRequest> execute(CurrentUser actor, UUID requestedUserId) {
        if (requestedUserId != null && !requestedUserId.equals(actor.id())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN,
                    "An export can only be requested for the authenticated account"));
        }
        Instant now = clock.now();
        if (repository.lockAccount(actor.id()).isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        Optional<PrivacyRequest> latest = repository.findLatestExportRequest(actor.id());
        if (latest.isPresent()) {
            Instant retryAt = latest.get().requestedAt().plus(Duration.ofHours(throttleHours));
            if (retryAt.isAfter(now)) {
                long retryAfterSeconds = Math.max(1, Duration.between(now, retryAt).toSeconds());
                return Result.err(DomainError.of(ErrorCode.MARKETPLACE_EXPORT_THROTTLED,
                        "An export was requested within the last 24 hours",
                        Map.of("retryAfterSeconds", retryAfterSeconds)));
            }
        }
        UUID requestId = repository.insertRequest(actor.id(), PrivacyRequestType.EXPORT,
                PrivacyRequestStatus.REQUESTED, now, null, null, null);
        audit(actor.id(), "PRIVACY_EXPORT_REQUESTED", requestId, now);
        byte[] data = assembler.assemble(actor.id(), now);
        String archivePath = archive.store(actor.id(), requestId, ZipArchiveWriter.zip("data.json", data));
        Instant expiresAt = now.plus(Duration.ofHours(linkTtlHours));
        boolean attached;
        try {
            attached = repository.attachArchive(requestId, archivePath, expiresAt, now, now);
        } catch (RuntimeException ex) {
            archive.delete(archivePath);
            throw ex;
        }
        if (!attached) {
            archive.delete(archivePath);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "The export request changed before the archive was attached"));
        }
        audit(actor.id(), "PRIVACY_EXPORT_COMPLETED", requestId, now);
        return Result.ok(new PrivacyViews.ExportRequest(requestId, PrivacyRequestStatus.REQUESTED.name()));
    }

    private void audit(UUID actorId, String action, UUID requestId, Instant now) {
        String metadata = objectMapper.writeValueAsString(Map.of("requestId", requestId.toString()));
        repository.insertAudit(actorId, "USER", action, "USER", actorId, metadata, now);
    }
}
