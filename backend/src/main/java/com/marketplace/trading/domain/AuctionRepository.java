package com.marketplace.trading.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for auctions, bids and the close job (DB-012, DB-013, DB-027).
 */
public interface AuctionRepository {

    /**
     * Locks the auction row and then the listing row for a bid or buy-now (lock order: auction, bid, listing).
     *
     * @param listingId auction listing id
     * @return the locked auction state
     */
    Optional<Auction> lockAuction(UUID listingId);

    /**
     * Reads an auction without locking.
     *
     * @param listingId auction listing id
     * @return the auction state
     */
    Optional<Auction> findAuction(UUID listingId);

    /**
     * Claims due auctions for one close batch.
     *
     * @param now current instant
     * @param limit batch size
     * @return locked auctions ordered by end time
     */
    List<Auction> lockDueAuctions(Instant now, int limit);

    Optional<Bid> findBid(UUID bidId);

    List<Bid> findBids(UUID listingId, int size, int offset);

    long countBids(UUID listingId);

    void insertBid(Bid bid);

    void outbidActiveBids(UUID listingId);

    void updateHighBid(UUID listingId, UUID bidId, int bidCount, Instant now);

    boolean markBidStatus(UUID bidId, String status);

    void markActiveBidsLost(UUID listingId, UUID exceptBidId);

    boolean closeAuction(UUID listingId, String status, Instant now);

    /**
     * Records the price the auction closed at.
     *
     * @param listingId auction listing id
     * @param amountMinor final price in minor units
     * @param now current instant
     */
    void recordFinalPrice(UUID listingId, long amountMinor, Instant now);

    boolean expireListing(UUID listingId, Instant now);

    long startJobRun(String jobName, Instant now);

    void finishJobRun(long runId, int claimedCount, int failedCount, String status, Instant now);
}
