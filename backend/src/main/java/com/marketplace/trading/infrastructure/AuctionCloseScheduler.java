package com.marketplace.trading.infrastructure;

import com.marketplace.trading.application.CloseDueAuctions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Closes due auctions every 30 seconds (FR-705, ADR-006).
 */
@Component
public class AuctionCloseScheduler {

    private final CloseDueAuctions closeDueAuctions;

    public AuctionCloseScheduler(CloseDueAuctions closeDueAuctions) {
        this.closeDueAuctions = closeDueAuctions;
    }

    @Scheduled(fixedDelayString = "${marketplace.bidding.close-interval-ms:30000}",
            initialDelayString = "${marketplace.bidding.close-initial-delay-ms:15000}")
    public void run() {
        closeDueAuctions.runOnce();
    }
}
