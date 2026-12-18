package com.marketplace.platform.observability;

import com.marketplace.platform.domain.ClockPort;
import java.sql.Timestamp;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records one {@code scheduled_job_run} row per scheduled job invocation (FR-1206, AC-135).
 *
 * <p>Start and terminal-status writes use their own transactions so the run is observable even when
 * the job body fails or runs inside a rolled-back business transaction.
 */
@Component
public class ScheduledJobRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(ScheduledJobRecorder.class);

    private final JdbcTemplate jdbc;
    private final ClockPort clock;
    private final MetricRecorder metrics;
    private final TransactionTemplate newTransaction;

    public ScheduledJobRecorder(JdbcTemplate jdbc, ClockPort clock, MetricRecorder metrics,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.metrics = metrics;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Runs a job body, recording claimed and failed counts and a terminal SUCCESS or FAILED status.
     *
     * @param jobName stable job identifier
     * @param body job body returning its claimed and failed counts
     * @return the body result
     * @throws RuntimeException rethrown after the failure is recorded
     */
    public JobRunResult run(String jobName, Supplier<JobRunResult> body) {
        long runId = start(jobName);
        try {
            JobRunResult result = body.get();
            boolean failed = result.failedCount() > 0;
            finish(runId, result.claimedCount(), result.failedCount(), failed ? "FAILED" : "SUCCESS");
            if (failed) {
                metrics.increment(MetricName.SCHEDULED_JOB_FAILURES_TOTAL);
            }
            return result;
        } catch (RuntimeException ex) {
            LOG.error("Scheduled job {} failed", jobName, ex);
            finish(runId, 0, 1, "FAILED");
            metrics.increment(MetricName.SCHEDULED_JOB_FAILURES_TOTAL);
            throw ex;
        }
    }

    private long start(String jobName) {
        Long id = newTransaction.execute(status -> jdbc.queryForObject("""
                INSERT INTO scheduled_job_run (job_name, started_at, status) VALUES (?, ?, 'RUNNING')
                RETURNING id
                """, Long.class, jobName, Timestamp.from(clock.now())));
        return id == null ? 0L : id;
    }

    private void finish(long runId, int claimedCount, int failedCount, String terminalStatus) {
        try {
            newTransaction.executeWithoutResult(status -> jdbc.update("""
                    UPDATE scheduled_job_run
                    SET finished_at = ?, claimed_count = ?, failed_count = ?, status = ?
                    WHERE id = ?
                    """, Timestamp.from(clock.now()), claimedCount, failedCount, terminalStatus, runId));
        } catch (RuntimeException ex) {
            LOG.warn("Could not record terminal status for scheduled job run {}", runId);
        }
    }

    /**
     * Outcome of one job run.
     *
     * @param claimedCount items processed by the run
     * @param failedCount items that failed during the run
     */
    public record JobRunResult(int claimedCount, int failedCount) {
    }
}
