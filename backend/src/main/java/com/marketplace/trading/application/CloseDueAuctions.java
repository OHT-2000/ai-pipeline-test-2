package com.marketplace.trading.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import com.marketplace.trading.domain.AuctionRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Runs the due-auction close job and records each run (FR-705, FR-711, RULE-710, ADR-006).
 */
@Service
public class CloseDueAuctions {

    public static final String JOB_NAME = "auction-close";

    private static final Logger log = LoggerFactory.getLogger(CloseDueAuctions.class);

    private final AuctionRepository repository;
    private final AuctionBatchCloser closer;
    private final ClockPort clock;
    private final int batchSize;
    private final MetricRecorder metrics;

    public CloseDueAuctions(AuctionRepository repository, AuctionBatchCloser closer, ClockPort clock,
            @Value("${marketplace.bidding.close-batch-size:50}") int batchSize, MetricRecorder metrics) {
        this.repository = repository;
        this.closer = closer;
        this.clock = clock;
        this.batchSize = Math.max(1, batchSize);
        this.metrics = metrics;
    }

    /**
     * Claims and closes every due auction once and records one {@code scheduled_job_run} row.
     *
     * @return claimed and failed counts
     */
    public JobResult runOnce() {
        Instant now = clock.now();
        long runId = repository.startJobRun(JOB_NAME, now);
        int claimed = 0;
        int failed = 0;
        try {
            while (true) {
                int closed = closer.closeBatch(now, batchSize);
                claimed += closed;
                if (closed < batchSize) {
                    break;
                }
            }
            repository.finishJobRun(runId, claimed, failed, "SUCCESS", clock.now());
            return new JobResult(claimed, failed);
        } catch (RuntimeException ex) {
            log.error("Auction close job failed after {} closed auctions", claimed, ex);
            repository.finishJobRun(runId, claimed, failed + 1, "FAILED", clock.now());
            metrics.increment(MetricName.SCHEDULED_JOB_FAILURES_TOTAL);
            return new JobResult(claimed, failed + 1);
        }
    }

    /**
     * Outcome of one job run.
     *
     * @param claimedCount auctions closed by the run
     * @param failedCount auctions that failed to close
     */
    public record JobResult(int claimedCount, int failedCount) {
    }
}
