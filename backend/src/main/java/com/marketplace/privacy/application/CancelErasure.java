package com.marketplace.privacy.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cancels an erasure request during its grace period and restores the account
 * (FR-1305, RULE-1306, AC-143, AC-193).
 */
@Service
public class CancelErasure {

    private final PrivacyRepository repository;
    private final ClockPort clock;

    public CancelErasure(PrivacyRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Cancels the owner's open erasure request.
     *
     * @param userId authenticated account id
     * @return ACTIVE or a business error
     */
    @Transactional
    public Result<String> execute(UUID userId) {
        Optional<PrivacyRepository.AccountState> account = repository.lockAccount(userId);
        if (account.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        if ("DELETED".equals(account.get().status())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "A deleted account cannot be restored"));
        }
        if (!"PENDING_DELETION".equals(account.get().status())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND,
                    "No erasure request is pending for this account"));
        }
        Instant now = clock.now();
        Optional<PrivacyRequest> open = repository.findOpenRequest(userId, PrivacyRequestType.ERASURE);
        if (open.isPresent()) {
            PrivacyRequest request = open.get();
            if (request.graceEndsAt() != null && !request.graceEndsAt().isAfter(now)) {
                return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                        "The erasure grace period has ended"));
            }
            if (!repository.markCancelled(request.id(), now)) {
                return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                        "The erasure request changed before cancellation"));
            }
        }
        if (!repository.restoreActive(userId, now)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "The account could not be restored"));
        }
        repository.revokeAllRefreshTokens(userId, now);
        repository.invalidateSessionsBefore(userId, now);
        repository.insertAudit(userId, "USER", "ERASURE_CANCELLED", "USER", userId, "{}", now);
        return Result.ok("ACTIVE");
    }
}
