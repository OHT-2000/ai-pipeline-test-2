package com.marketplace.trading.infrastructure;

import com.marketplace.platform.domain.Money;
import com.marketplace.trading.domain.Auction;
import com.marketplace.trading.domain.AuctionRepository;
import com.marketplace.trading.domain.Bid;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for auctions, bids and the close job (DB-012, DB-013, DB-027).
 */
@Repository
public class JdbcAuctionRepository implements AuctionRepository {

    private static final String AUCTION_COLUMNS = """
            a.listing_id, l.seller_id, l.status AS listing_status, a.status, a.start_price_minor,
            a.reserve_price_minor, a.buy_now_price_minor, a.min_increment_minor, a.starts_at, a.ends_at,
            a.current_high_bid_id, a.bid_count, a.version, a.final_price_minor,
            (SELECT b.amount_minor FROM bid b WHERE b.id = a.current_high_bid_id) AS high_amount_minor
            """;

    private static final String AUCTION_FROM = """
            FROM auction a JOIN listing l ON l.id = a.listing_id
            """;

    private final JdbcTemplate jdbc;

    public JdbcAuctionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Auction> lockAuction(UUID listingId) {
        List<Auction> locked = jdbc.query("SELECT " + AUCTION_COLUMNS + AUCTION_FROM
                + " WHERE a.listing_id = ? FOR UPDATE OF a", auctionMapper(), listingId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        jdbc.query("SELECT id FROM listing WHERE id = ? FOR UPDATE", (rs, row) -> rs.getObject("id"),
                listingId);
        return locked.stream().findFirst().map(this::withFreshHighBid);
    }

    /**
     * Re-reads the high bid amount in a separate statement: after waiting for a row lock, the
     * correlated subquery of the locking statement may still use the pre-wait snapshot.
     */
    private Auction withFreshHighBid(Auction auction) {
        if (auction.currentHighBidId() == null) {
            return auction;
        }
        List<Long> amounts = jdbc.queryForList("SELECT amount_minor FROM bid WHERE id = ?", Long.class,
                auction.currentHighBidId());
        Long amount = amounts.isEmpty() ? auction.currentHighAmountMinor() : amounts.get(0);
        return new Auction(auction.listingId(), auction.sellerId(), auction.listingStatus(), auction.status(),
                auction.startPrice(), auction.reservePrice(), auction.buyNowPrice(), auction.minimumIncrement(),
                auction.startsAt(), auction.endsAt(), auction.currentHighBidId(), amount, auction.bidCount(),
                auction.version(), auction.finalPrice());
    }

    @Override
    public Optional<Auction> findAuction(UUID listingId) {
        return jdbc.query("SELECT " + AUCTION_COLUMNS + AUCTION_FROM + " WHERE a.listing_id = ?",
                auctionMapper(), listingId).stream().findFirst();
    }

    @Override
    public List<Auction> lockDueAuctions(Instant now, int limit) {
        return jdbc.query("SELECT " + AUCTION_COLUMNS + AUCTION_FROM
                + " WHERE a.status = 'OPEN' AND a.ends_at <= ?"
                + " ORDER BY a.ends_at, a.listing_id LIMIT ? FOR UPDATE OF a SKIP LOCKED",
                auctionMapper(), timestamp(now), limit);
    }

    @Override
    public Optional<Bid> findBid(UUID bidId) {
        return jdbc.query("""
                SELECT b.id, b.listing_id, b.bidder_id, u.display_name, b.amount_minor, b.status, b.placed_at
                FROM bid b JOIN app_user u ON u.id = b.bidder_id
                WHERE b.id = ?
                """, bidMapper(), bidId).stream().findFirst();
    }

    @Override
    public List<Bid> findBids(UUID listingId, int size, int offset) {
        return jdbc.query("""
                SELECT b.id, b.listing_id, b.bidder_id, u.display_name, b.amount_minor, b.status, b.placed_at
                FROM bid b JOIN app_user u ON u.id = b.bidder_id
                WHERE b.listing_id = ?
                ORDER BY b.placed_at DESC, b.id DESC
                LIMIT ? OFFSET ?
                """, bidMapper(), listingId, size, offset);
    }

    @Override
    public long countBids(UUID listingId) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM bid WHERE listing_id = ?", Long.class,
                listingId);
        return count == null ? 0 : count;
    }

    @Override
    public void insertBid(Bid bid) {
        jdbc.update("""
                INSERT INTO bid (id, listing_id, bidder_id, amount_minor, status, placed_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, bid.id(), bid.listingId(), bid.bidderId(), bid.amount().amountMinor(), bid.status(),
                timestamp(bid.placedAt()));
    }

    @Override
    public void outbidActiveBids(UUID listingId) {
        jdbc.update("UPDATE bid SET status = 'OUTBID' WHERE listing_id = ? AND status = 'ACTIVE'", listingId);
    }

    @Override
    public void updateHighBid(UUID listingId, UUID bidId, int bidCount, Instant now) {
        jdbc.update("""
                UPDATE auction SET current_high_bid_id = ?, bid_count = ?, updated_at = ?,
                    version = version + 1
                WHERE listing_id = ?
                """, bidId, bidCount, timestamp(now), listingId);
    }

    @Override
    public boolean markBidStatus(UUID bidId, String status) {
        return jdbc.update("UPDATE bid SET status = ? WHERE id = ?", status, bidId) == 1;
    }

    @Override
    public void markActiveBidsLost(UUID listingId, UUID exceptBidId) {
        if (exceptBidId == null) {
            jdbc.update("UPDATE bid SET status = 'LOST' WHERE listing_id = ? AND status = 'ACTIVE'",
                    listingId);
            return;
        }
        jdbc.update("UPDATE bid SET status = 'LOST' WHERE listing_id = ? AND status = 'ACTIVE' AND id <> ?",
                listingId, exceptBidId);
    }

    @Override
    public boolean closeAuction(UUID listingId, String status, Instant now) {
        return jdbc.update("""
                UPDATE auction SET status = ?, updated_at = ?, version = version + 1
                WHERE listing_id = ? AND status = 'OPEN'
                """, status, timestamp(now), listingId) == 1;
    }

    @Override
    public void recordFinalPrice(UUID listingId, long amountMinor, Instant now) {
        jdbc.update("""
                UPDATE auction SET final_price_minor = ?, updated_at = ?, version = version + 1
                WHERE listing_id = ?
                """, amountMinor, timestamp(now), listingId);
    }

    @Override
    public boolean expireListing(UUID listingId, Instant now) {
        return jdbc.update("""
                UPDATE listing SET status = 'EXPIRED', expired_at = ?, updated_at = ?, version = version + 1
                WHERE id = ? AND status = 'ACTIVE'
                """, timestamp(now), timestamp(now), listingId) == 1;
    }

    @Override
    public long startJobRun(String jobName, Instant now) {
        Long id = jdbc.queryForObject("""
                INSERT INTO scheduled_job_run (job_name, started_at, status) VALUES (?, ?, 'RUNNING')
                RETURNING id
                """, Long.class, jobName, timestamp(now));
        return id == null ? 0L : id;
    }

    @Override
    public void finishJobRun(long runId, int claimedCount, int failedCount, String status, Instant now) {
        jdbc.update("""
                UPDATE scheduled_job_run SET finished_at = ?, claimed_count = ?, failed_count = ?, status = ?
                WHERE id = ?
                """, timestamp(now), claimedCount, failedCount, status, runId);
    }

    private static RowMapper<Auction> auctionMapper() {
        return (rs, row) -> new Auction(rs.getObject("listing_id", UUID.class),
                rs.getObject("seller_id", UUID.class), rs.getString("listing_status"), rs.getString("status"),
                Money.eur(rs.getLong("start_price_minor")), money(rs, "reserve_price_minor"),
                money(rs, "buy_now_price_minor"), Money.eur(rs.getLong("min_increment_minor")),
                instant(rs, "starts_at"), instant(rs, "ends_at"),
                rs.getObject("current_high_bid_id", UUID.class),
                nullableLong(rs, "high_amount_minor"), rs.getInt("bid_count"), rs.getInt("version"),
                money(rs, "final_price_minor"));
    }

    private static RowMapper<Bid> bidMapper() {
        return (rs, row) -> new Bid(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getObject("bidder_id", UUID.class), rs.getString("display_name"),
                Money.eur(rs.getLong("amount_minor")), rs.getString("status"), instant(rs, "placed_at"));
    }

    private static Money money(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : Money.eur(value);
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
