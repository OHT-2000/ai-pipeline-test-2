package com.marketplace.privacy.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.privacy.domain.AnonymizationPlan;
import com.marketplace.privacy.domain.MediaRemoval;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestStatus;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

/**
 * Anonymizes one account in a single resumable transaction (FR-1305, RULE-1303, AC-144..AC-146, AC-227).
 */
@Service
public class AnonymizationExecutor {

    static final String DEFERRAL_REASON = "OPEN_OBLIGATIONS";

    private static final Logger LOG = LoggerFactory.getLogger(AnonymizationExecutor.class);

    private final PrivacyRepository repository;
    private final MediaRemoval mediaRemoval;
    private final ClockPort clock;
    private final ObjectMapper objectMapper;
    private final int deferralCapDays;

    public AnonymizationExecutor(PrivacyRepository repository, MediaRemoval mediaRemoval, ClockPort clock,
            ObjectMapper objectMapper,
            @Value("${marketplace.privacy.deferral-cap-days:90}") int deferralCapDays) {
        this.repository = repository;
        this.mediaRemoval = mediaRemoval;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.deferralCapDays = Math.max(1, deferralCapDays);
    }

    /**
     * Processes one due erasure request. Safe to retry: a completed request and an already
     * anonymized account are both no-ops.
     *
     * @param requestId erasure request id
     * @return true when the account was anonymized by this call
     */
    @Transactional
    public boolean anonymize(UUID requestId) {
        Instant now = clock.now();
        Optional<PrivacyRequest> found = repository.findRequest(requestId);
        if (found.isEmpty() || found.get().type() != PrivacyRequestType.ERASURE
                || !found.get().status().isOpen()) {
            return false;
        }
        PrivacyRequest request = found.get();
        UUID userId = request.userId();
        Optional<PrivacyRepository.AccountState> account = repository.lockAccount(userId);
        if (account.isEmpty()) {
            repository.markCompleted(requestId, now);
            return true;
        }
        String status = account.get().status();
        if ("DELETED".equals(status)) {
            repository.markCompleted(requestId, now);
            return true;
        }
        if (!"PENDING_DELETION".equals(status)) {
            repository.markCancelled(requestId, now);
            return false;
        }
        if (repository.isLastActiveAdmin(userId)) {
            LOG.warn("Erasure request {} kept pending: the subject is the last active administrator", requestId);
            return false;
        }
        Instant cap = request.requestedAt().plus(Duration.ofDays(deferralCapDays));
        boolean obligations = repository.hasPaidObligations(userId) || repository.hasOpenAuctions(userId);
        if (obligations && now.isBefore(cap)) {
            defer(request, cap, now);
            return false;
        }
        repository.cancelAwaitingPaymentOrders(userId, now);
        List<String> mediaPaths = repository.detachListingImages(userId);
        repository.archiveListings(userId, now);
        repository.deleteRoles(userId);
        repository.deleteRefreshTokens(userId);
        repository.deleteResetTokens(userId);
        repository.softDeleteComments(userId, now);
        repository.softDeleteInquiryMessages(userId, now);
        repository.anonymizeAccount(AnonymizationPlan.forUser(userId, now));
        repository.markCompleted(requestId, now);
        audit(userId, "PRIVACY_ERASURE_COMPLETED", requestId, now);
        removeAfterCommit(mediaPaths);
        return true;
    }

    private void defer(PrivacyRequest request, Instant cap, Instant now) {
        if (request.status() == PrivacyRequestStatus.DEFERRED) {
            return;
        }
        repository.markDeferred(request.id(), DEFERRAL_REASON, cap, now);
        audit(request.userId(), "PRIVACY_ERASURE_DEFERRED", request.id(), now);
    }

    private void audit(UUID userId, String action, UUID requestId, Instant now) {
        String metadata = objectMapper.writeValueAsString(Map.of("requestId", requestId.toString()));
        repository.insertAudit(null, "SYSTEM", action, "USER", userId, metadata, now);
    }

    private void removeAfterCommit(List<String> mediaPaths) {
        if (mediaPaths.isEmpty()) {
            return;
        }
        Runnable removal = () -> mediaPaths.forEach(path -> {
            if (!mediaRemoval.remove(path)) {
                LOG.warn("Stored media object could not be removed; the retry job will try again");
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    removal.run();
                }
            });
        } else {
            removal.run();
        }
    }
}
