package com.marketplace.trading.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import com.marketplace.trading.domain.Auction;
import com.marketplace.trading.domain.AuctionRepository;
import com.marketplace.trading.domain.Bid;
import com.marketplace.trading.domain.BidPolicy;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Bid placement with eligibility, amount, concurrency and idempotency rules (FR-701..FR-703, FR-710,
 * RULE-701..RULE-704, RULE-709).
 */
@Service
public class PlaceBid {

    private static final Set<String> PUBLIC_LISTING_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");
    private static final long MAX_AMOUNT_MINOR = 100_000_000L;

    private final AuctionRepository repository;
    private final BidRateLimitPort rateLimit;
    private final PublishListingEvent publisher;
    private final ClockPort clock;
    private final MetricRecorder metrics;

    public PlaceBid(AuctionRepository repository, BidRateLimitPort rateLimit, PublishListingEvent publisher,
            ClockPort clock, MetricRecorder metrics) {
        this.repository = repository;
        this.rateLimit = rateLimit;
        this.publisher = publisher;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Places a bid on an auction (FR-701, FR-702).
     *
     * @param actor authenticated bidder
     * @param listingId auction listing
     * @param amountMinor bid amount in minor units
     * @return the accepted bid or a business error
     */
    @Transactional
    public Result<BidViews.PlaceBidResponse> place(CurrentUser actor, UUID listingId, Long amountMinor) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        if (amountMinor == null || amountMinor < 1 || amountMinor > MAX_AMOUNT_MINOR) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED,
                    "Enter a bid amount between 0,01 € and 1 000 000,00 €");
        }
        OptionalInt retryAfter = rateLimit.consume(actor.id());
        if (retryAfter.isPresent()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_RATE_LIMITED, "Too many bids",
                    Map.of("retryAfterSeconds", retryAfter.getAsInt())));
        }
        Optional<Auction> locked = repository.lockAuction(listingId);
        if (locked.isEmpty() || !PUBLIC_LISTING_STATUSES.contains(locked.get().listingStatus())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
        }
        Auction auction = locked.get();
        if (auction.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_BIDDING, "You cannot bid on your own listing");
        }
        if (actor.status() != AccountStatus.ACTIVE) {
            return Result.err(ErrorCode.MARKETPLACE_ACCOUNT_SUSPENDED, "Account is suspended");
        }
        Instant now = clock.now();
        if (!auction.isOpenAt(now)) {
            return Result.err(ErrorCode.MARKETPLACE_AUCTION_CLOSED, "This auction has ended");
        }
        long minimum = BidPolicy.minimumAcceptable(auction.startPrice().amountMinor(),
                auction.currentHighAmountMinor(), auction.minimumIncrement().amountMinor(), auction.bidCount());
        if (amountMinor < minimum) {
            return rejectedAmount(auction, amountMinor, minimum);
        }
        UUID bidId = UUID.randomUUID();
        try {
            repository.outbidActiveBids(listingId);
            repository.insertBid(new Bid(bidId, listingId, actor.id(), actor.displayName(),
                    Money.eur(amountMinor), "ACTIVE", now));
        } catch (DataIntegrityViolationException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_BID_OUTBID,
                    "Another bid was placed first", highMeta(auction)));
        }
        int bidCount = auction.bidCount() + 1;
        repository.updateHighBid(listingId, bidId, bidCount, now);
        Money currentHigh = Money.eur(amountMinor);
        Money minimumNext = Money.eur(amountMinor + auction.minimumIncrement().amountMinor());
        publisher.afterCommit(listingId, "bid", new BidViews.BidEventPayload(listingId, currentHigh, bidCount,
                minimumNext, BidPolicy.maskDisplayName(actor.displayName()), now));
        metrics.increment(MetricName.BIDS_ACCEPTED_TOTAL);
        return Result.ok(new BidViews.PlaceBidResponse(
                new BidViews.BidView(bidId, currentHigh, "ACTIVE", now), currentHigh, bidCount, minimumNext));
    }

    private static Result<BidViews.PlaceBidResponse> rejectedAmount(Auction auction, long amountMinor,
            long minimum) {
        if (BidPolicy.lostSameAmountRace(amountMinor, auction.currentHighAmountMinor(), auction.bidCount())) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_BID_OUTBID,
                    "Another bid was placed first", highMeta(auction)));
        }
        return Result.err(DomainError.of(ErrorCode.MARKETPLACE_BID_TOO_LOW,
                "The minimum acceptable bid is " + minimum + " minor units",
                Map.of("minimumAcceptableAmountMinor", minimum)));
    }

    private static Map<String, Object> highMeta(Auction auction) {
        return auction.currentHighAmountMinor() == null ? Map.of()
                : Map.of("currentHighAmountMinor", auction.currentHighAmountMinor());
    }
}
