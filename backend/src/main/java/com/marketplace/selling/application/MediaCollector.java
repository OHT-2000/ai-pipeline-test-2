package com.marketplace.selling.application;

import com.marketplace.platform.observability.ScheduledJobRecorder;
import com.marketplace.platform.observability.ScheduledJobRecorder.JobRunResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes unattached or deleted media after the retention window (FR-512, AC-212).
 */
@Component
public class MediaCollector {

    public static final String JOB_NAME = "media-gc";

    private final MediaGcRunner runner;
    private final ScheduledJobRecorder recorder;

    public MediaCollector(MediaGcRunner runner, ScheduledJobRecorder recorder) {
        this.runner = runner;
        this.recorder = recorder;
    }

    /**
     * Runs one collection pass.
     *
     * @return number of removed media rows
     */
    @Scheduled(fixedDelayString = "${marketplace.media.gc-interval-ms:3600000}",
            initialDelayString = "${marketplace.media.gc-initial-delay-ms:60000}")
    public int collect() {
        return recorder.run(JOB_NAME, () -> new JobRunResult(runner.collectOrphans(), 0)).claimedCount();
    }
}
