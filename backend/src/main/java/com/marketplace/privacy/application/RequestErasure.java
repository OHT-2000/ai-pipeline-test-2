package com.marketplace.privacy.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.privacy.api.PrivacyViews;
import com.marketplace.privacy.domain.PrivacyRepository;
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
 * Records an erasure request, enters the grace period and revokes sessions
 * (FR-1304, RULE-1303, AC-142, AC-143, AC-145, AC-226, AC-227, AC-228).
 */
@Service
public class RequestErasure {

    static final String REASON_PAID_ORDER = "PAID_ORDER";
    static final String REASON_OPEN_AUCTION = "OPEN_AUCTION";
    static final String REASON_BOTH = "PAID_ORDER_AND_OPEN_AUCTION";

    private final PrivacyRepository repository;
    private final ClockPort clock;
    private final ObjectMapper objectMapper;
    private final int graceDays;
    private final int deferralCapDays;

    public RequestErasure(PrivacyRepository repository, ClockPort clock, ObjectMapper objectMapper,
            @Value("${marketplace.privacy.erasure-grace-days:30}") int graceDays,
            @Value("${marketplace.privacy.deferral-cap-days:90}") int deferralCapDays) {
        this.repository = repository;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.graceDays = Math.max(1, graceDays);
        this.deferralCapDays = Math.max(graceDays, deferralCapDays);
    }

    /**
     * Starts erasure for the authenticated account.
     *
     * @param actor authenticated owner
     * @param requestedUserId optional subject id from the body
     * @return the accepted request or a business error
     */
    @Transactional
    public Result<PrivacyViews.ErasureRequest> execute(CurrentUser actor, UUID requestedUserId) {
        if (requestedUserId != null && !requestedUserId.equals(actor.id())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN,
                    "Erasure can only be requested for the authenticated account"));
        }
        Instant now = clock.now();
        Optional<PrivacyRepository.AccountState> account = repository.lockAccount(actor.id());
        if (account.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        if (!"ACTIVE".equals(account.get().status())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only an active account can start erasure"));
        }
        if (repository.findOpenRequest(actor.id(), PrivacyRequestType.ERASURE).isPresent()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "An erasure request is already pending"));
        }
        if (repository.isLastActiveAdmin(actor.id())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_LAST_ADMIN,
                    "The last active administrator cannot erase their account"));
        }
        boolean paidOrders = repository.hasPaidObligations(actor.id());
        boolean openAuctions = repository.hasOpenAuctions(actor.id());
        String reason = deferralReason(paidOrders, openAuctions);
        Instant graceEndsAt = now.plus(Duration.ofDays(graceDays));
        Instant deferredUntil = reason == null ? null : now.plus(Duration.ofDays(deferralCapDays));
        UUID requestId = repository.insertRequest(actor.id(), PrivacyRequestType.ERASURE,
                reason == null ? PrivacyRequestStatus.REQUESTED : PrivacyRequestStatus.DEFERRED,
                now, graceEndsAt, reason, deferredUntil);
        repository.cancelAwaitingPaymentOrders(actor.id(), now);
        repository.markPendingDeletion(actor.id(), now);
        repository.revokeAllRefreshTokens(actor.id(), now);
        String metadata = objectMapper.writeValueAsString(Map.of(
                "requestId", requestId.toString(),
                "deferred", reason != null));
        repository.insertAudit(actor.id(), "USER", "PRIVACY_ERASURE_REQUESTED", "USER", actor.id(),
                metadata, now);
        return Result.ok(new PrivacyViews.ErasureRequest(requestId,
                reason == null ? PrivacyRequestStatus.REQUESTED.name() : PrivacyRequestStatus.DEFERRED.name(),
                graceEndsAt, reason, deferredUntil));
    }

    private static String deferralReason(boolean paidOrders, boolean openAuctions) {
        if (paidOrders && openAuctions) {
            return REASON_BOTH;
        }
        if (paidOrders) {
            return REASON_PAID_ORDER;
        }
        return openAuctions ? REASON_OPEN_AUCTION : null;
    }
}
