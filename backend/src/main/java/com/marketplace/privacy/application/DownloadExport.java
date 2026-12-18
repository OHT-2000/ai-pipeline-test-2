package com.marketplace.privacy.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.domain.ExportArchive;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves one owner-only export archive for 24 hours (FR-1303, AC-141, AC-229).
 */
@Service
public class DownloadExport {

    private final PrivacyRepository repository;
    private final ExportArchive archive;
    private final ClockPort clock;

    public DownloadExport(PrivacyRepository repository, ExportArchive archive, ClockPort clock) {
        this.repository = repository;
        this.archive = archive;
        this.clock = clock;
    }

    /**
     * Loads the archive when the caller owns it and the link is valid.
     *
     * @param actor authenticated owner
     * @param requestId export request id
     * @return archive bytes or a business error
     */
    @Transactional(readOnly = true)
    public Result<ExportDownload> execute(CurrentUser actor, UUID requestId) {
        Instant now = clock.now();
        Optional<PrivacyRequest> found = repository.findRequest(requestId);
        if (found.isEmpty() || found.get().type() != PrivacyRequestType.EXPORT
                || !found.get().userId().equals(actor.id())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Export was not found"));
        }
        PrivacyRequest request = found.get();
        if (request.isArchiveExpired(now)) {
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_NOT_FOUND,
                    "The export download link has expired", java.util.List.of(),
                    Map.of("reason", "EXPORT_LINK_EXPIRED")));
        }
        if (!request.isArchiveDownloadable(now)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "The export is not ready for download"));
        }
        Optional<byte[]> content = archive.load(request.archivePath());
        if (content.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Export was not found"));
        }
        return Result.ok(new ExportDownload(content.get(), "privacy-export-" + requestId + ".zip"));
    }

    /**
     * Downloadable archive bytes.
     *
     * @param content ZIP bytes
     * @param filename suggested download filename
     */
    public record ExportDownload(byte[] content, String filename) {
    }
}
