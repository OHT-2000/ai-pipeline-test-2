package com.marketplace.privacy.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.api.PrivacyViews;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestStatus;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Records an admin status change with one audit row (FR-1312, RULE-1307, AC-230).
 *
 * <p>The update only changes the recorded request; it never anonymizes an account or exposes
 * archive contents.
 */
@Service
public class UpdatePrivacyRequestStatus {

    private final PrivacyRepository repository;
    private final ClockPort clock;
    private final ObjectMapper objectMapper;

    public UpdatePrivacyRequestStatus(PrivacyRepository repository, ClockPort clock, ObjectMapper objectMapper) {
        this.repository = repository;
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    /**
     * Moves one REQUESTED request to COMPLETED or CANCELLED.
     *
     * @param actor authenticated administrator
     * @param requestId request id
     * @param rawStatus target status from the body
     * @return updated metadata or a business error
     */
    @Transactional
    public Result<PrivacyViews.AdminRequest> execute(CurrentUser actor, UUID requestId, String rawStatus) {
        PrivacyRequestStatus target = parseTarget(rawStatus);
        if (target == null) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_VALIDATION_FAILED,
                    "status must be COMPLETED or CANCELLED"));
        }
        Optional<PrivacyRequest> found = repository.findRequest(requestId);
        if (found.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Privacy request was not found"));
        }
        PrivacyRequest request = found.get();
        if (request.status() != PrivacyRequestStatus.REQUESTED) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only a requested privacy request can be updated"));
        }
        if (target == PrivacyRequestStatus.COMPLETED && request.type() == PrivacyRequestType.ERASURE) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Erasure requests are completed by anonymization; cancel the request instead"));
        }
        Instant now = clock.now();
        if (target == PrivacyRequestStatus.CANCELLED && request.type() == PrivacyRequestType.ERASURE) {
            Optional<PrivacyRepository.AccountState> account = repository.lockAccount(request.userId());
            if (account.isEmpty() || "DELETED".equals(account.get().status())) {
                return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                        "A deleted account cannot be restored"));
            }
            if ("PENDING_DELETION".equals(account.get().status())) {
                if (!repository.restoreActive(request.userId(), now)) {
                    return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                            "The account could not be restored"));
                }
                repository.revokeAllRefreshTokens(request.userId(), now);
                repository.invalidateSessionsBefore(request.userId(), now);
            }
        }
        if (!repository.updateStatus(requestId, PrivacyRequestStatus.REQUESTED, target, now)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "The privacy request changed before the update"));
        }
        String metadata = objectMapper.writeValueAsString(Map.of(
                "requestId", requestId.toString(),
                "from", PrivacyRequestStatus.REQUESTED.name(),
                "to", target.name()));
        repository.insertAudit(actor.id(), "ADMIN", "PRIVACY_REQUEST_STATUS_UPDATED", "USER",
                request.userId(), metadata, now);
        PrivacyRequest updated = repository.findRequest(requestId).orElse(request);
        return Result.ok(PrivacyViews.AdminRequest.from(updated));
    }

    private static PrivacyRequestStatus parseTarget(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            PrivacyRequestStatus status = PrivacyRequestStatus.valueOf(raw.toUpperCase(Locale.ROOT));
            return status == PrivacyRequestStatus.COMPLETED || status == PrivacyRequestStatus.CANCELLED
                    ? status : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
