package com.marketplace.trading.infrastructure;

import com.marketplace.trading.application.TradingService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Expires unpaid orders and completes paid orders on a timer (FR-806, FR-807). */
@Component
public class TradingScheduler {

    private final TradingService trading;

    public TradingScheduler(TradingService trading) {
        this.trading = trading;
    }

    @Scheduled(fixedDelayString = "${marketplace.trading.job-interval-ms:60000}",
            initialDelayString = "${marketplace.trading.job-initial-delay-ms:30000}")
    public void run() {
        trading.expireOrders();
        trading.autoCompleteOrders();
    }
}
