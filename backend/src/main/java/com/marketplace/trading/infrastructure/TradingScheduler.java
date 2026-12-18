package com.marketplace.trading.infrastructure;

import com.marketplace.platform.observability.ScheduledJobRecorder;
import com.marketplace.platform.observability.ScheduledJobRecorder.JobRunResult;
import com.marketplace.trading.application.TradingService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Expires unpaid orders and completes paid orders on a timer (FR-806, FR-807). */
@Component
public class TradingScheduler {

    public static final String JOB_NAME = "order-maintenance";

    private final TradingService trading;
    private final ScheduledJobRecorder recorder;

    public TradingScheduler(TradingService trading, ScheduledJobRecorder recorder) {
        this.trading = trading;
        this.recorder = recorder;
    }

    @Scheduled(fixedDelayString = "${marketplace.trading.job-interval-ms:60000}",
            initialDelayString = "${marketplace.trading.job-initial-delay-ms:30000}")
    public void run() {
        recorder.run(JOB_NAME, () -> {
            int expired = trading.expireOrders();
            int completed = trading.autoCompleteOrders();
            return new JobRunResult(expired + completed, 0);
        });
    }
}
