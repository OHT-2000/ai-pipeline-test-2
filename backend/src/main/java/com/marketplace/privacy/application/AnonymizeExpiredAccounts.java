package com.marketplace.privacy.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.privacy.domain.MediaRemoval;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Runs due erasure anonymization and retries pending media removals (FR-1305, AC-144..AC-146).
 */
@Service
public class AnonymizeExpiredAccounts {

    public static final String JOB_NAME = "privacy-anonymization";

    private static final Logger LOG = LoggerFactory.getLogger(AnonymizeExpiredAccounts.class);

    private final PrivacyRepository repository;
    private final AnonymizationExecutor executor;
    private final MediaRemoval mediaRemoval;
    private final ClockPort clock;
    private final int batchSize;

    public AnonymizeExpiredAccounts(PrivacyRepository repository, AnonymizationExecutor executor,
            MediaRemoval mediaRemoval, ClockPort clock,
            @Value("${marketplace.privacy.anonymization-batch-size:50}") int batchSize) {
        this.repository = repository;
        this.executor = executor;
        this.mediaRemoval = mediaRemoval;
        this.clock = clock;
        this.batchSize = Math.max(1, batchSize);
    }

    /**
     * Processes one batch of due requests and one batch of pending media removals.
     *
     * @return anonymized and failed counts
     */
    public JobOutcome runOnce() {
        Instant now = clock.now();
        List<PrivacyRequest> due = repository.findDueErasureRequests(now, batchSize);
        int anonymized = 0;
        int failed = 0;
        for (PrivacyRequest request : due) {
            try {
                if (executor.anonymize(request.id())) {
                    anonymized++;
                }
            } catch (RuntimeException ex) {
                failed++;
                LOG.error("Erasure anonymization failed for request {}", request.id(), ex);
            }
        }
        return new JobOutcome(anonymized, failed + retryMediaRemovals());
    }

    private int retryMediaRemovals() {
        int failed = 0;
        for (PrivacyRepository.PendingMedia media : repository.findPendingMediaDeletions(batchSize)) {
            if (mediaRemoval.remove(media.storagePath())) {
                repository.deleteMediaRow(media.id());
            } else {
                failed++;
            }
        }
        return failed;
    }

    /**
     * One anonymization run.
     *
     * @param anonymized accounts anonymized
     * @param failed accounts or media removals that need a retry
     */
    public record JobOutcome(int anonymized, int failed) {
    }
}
