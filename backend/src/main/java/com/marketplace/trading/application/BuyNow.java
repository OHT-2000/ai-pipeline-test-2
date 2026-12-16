package com.marketplace.trading.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.trading.domain.Auction;
import com.marketplace.trading.domain.AuctionRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Buy-now on an auction (FR-704, RULE-702, RULE-707).
 */
@Service
public class BuyNow {

    private static final Set<String> PUBLIC_LISTING_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");

    private final AuctionRepository repository;
    private final TradingService orders;
    private final PublishListingEvent publisher;
    private final ClockPort clock;

    public BuyNow(AuctionRepository repository, TradingService orders, PublishListingEvent publisher,
            ClockPort clock) {
        this.repository = repository;
        this.orders = orders;
        this.publisher = publisher;
        this.clock = clock;
    }

    /**
     * Buys an auction listing at its buy-now price and closes the auction.
     *
     * @param actor authenticated buyer
     * @param listingId auction listing
     * @return the created order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> buy(CurrentUser actor, UUID listingId) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        Optional<Auction> locked = repository.lockAuction(listingId);
        if (locked.isEmpty() || !PUBLIC_LISTING_STATUSES.contains(locked.get().listingStatus())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        Auction auction = locked.get();
        if (auction.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_BIDDING, "You cannot buy your own listing");
        }
        Instant now = clock.now();
        if (auction.buyNowPrice() == null || !auction.isOpenAt(now)) {
            return Result.err(ErrorCode.MARKETPLACE_BUY_NOW_UNAVAILABLE,
                    "Buy now is not available for this listing");
        }
        Result<TradingViews.OrderView> created = orders.create(actor, listingId);
        if (!created.isOk()) {
            return created;
        }
        repository.closeAuction(listingId, "CLOSED_SOLD", now);
        repository.recordFinalPrice(listingId, auction.buyNowPrice().amountMinor(), now);
        repository.outbidActiveBids(listingId);
        publisher.afterCommit(listingId, "closed", new BidViews.ClosedEventPayload(listingId, "CLOSED_SOLD",
                "SOLD", auction.buyNowPrice()));
        return created;
    }
}
