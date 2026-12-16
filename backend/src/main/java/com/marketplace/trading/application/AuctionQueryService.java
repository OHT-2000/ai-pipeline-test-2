package com.marketplace.trading.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import com.marketplace.trading.domain.Auction;
import com.marketplace.trading.domain.AuctionRepository;
import com.marketplace.trading.domain.Bid;
import com.marketplace.trading.domain.BidPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public auction reads for the listing detail, bid history and event stream (FR-713, FR-714, RULE-605).
 */
@Service
public class AuctionQueryService {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final Set<String> PUBLIC_LISTING_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");

    private final AuctionRepository repository;
    private final ClockPort clock;

    public AuctionQueryService(AuctionRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Builds the public auction state of one listing.
     *
     * @param listingId listing id
     * @return the public state or not-found
     */
    @Transactional(readOnly = true)
    public Result<BidViews.AuctionStateView> state(UUID listingId) {
        Optional<Auction> found = repository.findAuction(listingId);
        if (found.isEmpty() || !PUBLIC_LISTING_STATUSES.contains(found.get().listingStatus())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        Auction auction = found.get();
        Instant now = clock.now();
        long remaining = Math.max(0L, Duration.between(now, auction.endsAt()).getSeconds());
        // One price source for the whole payload: the final sale price once closed, otherwise the high bid.
        Money currentPrice = auction.currentHighBid();
        boolean closed = auction.finalPrice() != null || !"OPEN".equals(auction.status());
        Money nextMinimum = closed ? null : minimumNextBid(auction);
        boolean reserveMet = BidPolicy.reserveMet(currentPrice == null ? null : currentPrice.amountMinor(),
                auction.reservePrice() == null ? null : auction.reservePrice().amountMinor());
        return Result.ok(new BidViews.AuctionStateView(auction.listingId(), auction.status(),
                auction.listingStatus(), auction.startPrice(), auction.buyNowPrice(), auction.minimumIncrement(),
                currentPrice, nextMinimum, auction.bidCount(), reserveMet, auction.endsAt(), remaining));
    }

    /**
     * Lists accepted bids of one listing with masked bidder names.
     *
     * @param listingId listing id
     * @param page zero-based page
     * @param size page size
     * @return page of public bids or not-found/invalid-filter
     */
    @Transactional(readOnly = true)
    public Result<TradingPage<BidViews.PublicBidView>> bids(UUID listingId, int page, int size) {
        Optional<Auction> found = repository.findAuction(listingId);
        if (found.isEmpty() || !PUBLIC_LISTING_STATUSES.contains(found.get().listingStatus())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        if (page < 0 || size <= 0) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, "Pagination values are out of range");
        }
        int pageSize = Math.min(size, MAX_SIZE);
        long total = repository.countBids(listingId);
        List<BidViews.PublicBidView> content = repository.findBids(listingId, pageSize, page * pageSize).stream()
                .map(AuctionQueryService::publicView)
                .toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new TradingPage<>(content, page, pageSize, total, totalPages));
    }

    /**
     * Minimum next bid for a snapshot.
     *
     * @param auction auction state
     * @return minimum next bid
     */
    public static Money minimumNextBid(Auction auction) {
        return Money.eur(BidPolicy.minimumAcceptable(auction.startPrice().amountMinor(),
                auction.currentHighAmountMinor(), auction.minimumIncrement().amountMinor(), auction.bidCount()));
    }

    /**
     * Default page size for the public bid history.
     *
     * @return default size
     */
    public static int defaultSize() {
        return DEFAULT_SIZE;
    }

    static BidViews.PublicBidView publicView(Bid bid) {
        return new BidViews.PublicBidView(bid.amount(), bid.placedAt(),
                BidPolicy.maskDisplayName(bid.bidderDisplayName()));
    }
}
