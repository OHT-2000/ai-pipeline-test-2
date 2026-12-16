package com.marketplace.trading.application;

import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import com.marketplace.trading.domain.Auction;
import com.marketplace.trading.domain.AuctionRepository;
import com.marketplace.trading.domain.Bid;
import com.marketplace.trading.domain.BidPolicy;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes one claimed batch of due auctions and hands the winner to the order service (FR-705..FR-708,
 * RULE-706, RULE-708, RULE-710, ADR-006).
 */
@Service
public class AuctionBatchCloser {

    private static final Logger log = LoggerFactory.getLogger(AuctionBatchCloser.class);

    private final AuctionRepository repository;
    private final TradingService orders;
    private final PublishListingEvent publisher;

    public AuctionBatchCloser(AuctionRepository repository, TradingService orders,
            PublishListingEvent publisher) {
        this.repository = repository;
        this.orders = orders;
        this.publisher = publisher;
    }

    /**
     * Claims and closes due auctions in one transaction.
     *
     * @param now current instant
     * @param limit batch size
     * @return number of auctions closed by this call
     */
    @Transactional
    public int closeBatch(Instant now, int limit) {
        List<Auction> due = repository.lockDueAuctions(now, limit);
        int closed = 0;
        for (Auction auction : due) {
            if (closeOne(auction, now)) {
                closed++;
            }
        }
        return closed;
    }

    private boolean closeOne(Auction auction, Instant now) {
        if (!"OPEN".equals(auction.status()) || auction.endsAt().isAfter(now)) {
            return false;
        }
        boolean tradeable = "ACTIVE".equals(auction.listingStatus());
        Bid high = auction.currentHighBidId() == null ? null
                : repository.findBid(auction.currentHighBidId()).orElse(null);
        boolean winner = tradeable && high != null
                && BidPolicy.reserveMet(high.amount().amountMinor(),
                        auction.reservePrice() == null ? null : auction.reservePrice().amountMinor());
        if (winner) {
            return closeSold(auction, high, now);
        }
        if (!repository.closeAuction(auction.listingId(), "CLOSED_UNSOLD", now)) {
            return false;
        }
        repository.markActiveBidsLost(auction.listingId(), null);
        if (tradeable) {
            repository.expireListing(auction.listingId(), now);
        }
        publisher.afterCommit(auction.listingId(), "closed", new BidViews.ClosedEventPayload(
                auction.listingId(), "CLOSED_UNSOLD", tradeable ? "EXPIRED" : auction.listingStatus(), null));
        log.info("Auction {} closed unsold (listing status {})", auction.listingId(), auction.listingStatus());
        return true;
    }

    private boolean closeSold(Auction auction, Bid high, Instant now) {
        Money winningAmount = high.amount();
        Result<TradingViews.OrderView> order = orders.createAuctionWin(auction.listingId(), high.bidderId(),
                winningAmount);
        if (!order.isOk()) {
            throw new IllegalStateException("Auction " + auction.listingId()
                    + " could not create the winning order: " + order.failure().orElseThrow().code());
        }
        if (!repository.closeAuction(auction.listingId(), "CLOSED_SOLD", now)) {
            throw new IllegalStateException("Auction " + auction.listingId() + " was already closed");
        }
        repository.markBidStatus(high.id(), "WON");
        repository.recordFinalPrice(auction.listingId(), winningAmount.amountMinor(), now);
        repository.markActiveBidsLost(auction.listingId(), high.id());
        publisher.afterCommit(auction.listingId(), "closed", new BidViews.ClosedEventPayload(
                auction.listingId(), "CLOSED_SOLD", "SOLD", winningAmount));
        log.info("Auction {} closed sold for {} to bidder {}", auction.listingId(),
                winningAmount.amountMinor(), high.bidderId());
        return true;
    }
}
