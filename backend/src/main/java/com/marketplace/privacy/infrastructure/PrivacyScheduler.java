package com.marketplace.privacy.infrastructure;

import com.marketplace.platform.observability.ScheduledJobRecorder;
import com.marketplace.platform.observability.ScheduledJobRecorder.JobRunResult;
import com.marketplace.privacy.application.AnonymizeExpiredAccounts;
import com.marketplace.privacy.application.RunRetention;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Schedules the erasure anonymization and retention jobs and records every run
 * (FR-1305, FR-1308, AC-135, AC-147).
 */
@Component
public class PrivacyScheduler {

    private final AnonymizeExpiredAccounts anonymization;
    private final RunRetention retention;
    private final ScheduledJobRecorder recorder;

    public PrivacyScheduler(AnonymizeExpiredAccounts anonymization, RunRetention retention,
            ScheduledJobRecorder recorder) {
        this.anonymization = anonymization;
        this.retention = retention;
        this.recorder = recorder;
    }

    @Scheduled(fixedDelayString = "${marketplace.privacy.anonymization-interval-ms:3600000}",
            initialDelayString = "${marketplace.privacy.anonymization-initial-delay-ms:90000}")
    public void anonymize() {
        recorder.run(AnonymizeExpiredAccounts.JOB_NAME, () -> {
            AnonymizeExpiredAccounts.JobOutcome outcome = anonymization.runOnce();
            return new JobRunResult(outcome.anonymized(), outcome.failed());
        });
    }

    @Scheduled(fixedDelayString = "${marketplace.privacy.retention-interval-ms:86400000}",
            initialDelayString = "${marketplace.privacy.retention-initial-delay-ms:120000}")
    public void retain() {
        recorder.run(RunRetention.JOB_NAME, () -> new JobRunResult(retention.runOnce().total(), 0));
    }
}
