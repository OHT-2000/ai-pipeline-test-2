package com.marketplace.trading.infrastructure;

import com.marketplace.platform.domain.Money;
import com.marketplace.trading.domain.ListingOrderInfo;
import com.marketplace.trading.domain.OrderRepository;
import com.marketplace.trading.domain.OrderRow;
import com.marketplace.trading.domain.PaymentRow;
import com.marketplace.trading.domain.RatingRow;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** PostgreSQL adapter for FEAT-008 tables. */
@Repository
public class JdbcOrderRepository implements OrderRepository {

    private static final String ORDER_SELECT = """
            select o.id, o.listing_id, l.title, o.buyer_id, b.display_name as buyer_name,
                   o.seller_id, s.display_name as seller_name, s.email as seller_email,
                   s.phone_e164 as seller_phone, b.email as buyer_email, b.phone_e164 as buyer_phone,
                   b.status as buyer_status, s.status as seller_status, o.origin, o.sale_mode,
                   o.item_price_minor, o.fee_minor, o.total_minor, o.status, o.payment_due_at,
                   o.paid_at, o.completed_at, o.created_at,
                   p.provider, p.status as payment_status, p.captured_at, r.stars, r.created_at as rated_at
            from marketplace_order o
            join listing l on l.id = o.listing_id
            join app_user b on b.id = o.buyer_id
            join app_user s on s.id = o.seller_id
            left join payment p on p.order_id = o.id and p.status = 'CAPTURED'
            left join order_rating r on r.order_id = o.id
            """;

    private final JdbcTemplate jdbc;

    public JdbcOrderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ListingOrderInfo> findListing(UUID listingId) {
        List<ListingOrderInfo> rows = jdbc.query("""
                select l.id, l.title, l.seller_id, l.status, l.sale_mode, l.price_minor,
                       a.buy_now_price_minor
                from listing l
                left join auction a on a.listing_id = l.id
                where l.id = ?
                """, (rs, rowNum) -> new ListingOrderInfo(rs.getObject("id", UUID.class),
                rs.getString("title"), rs.getObject("seller_id", UUID.class), rs.getString("status"),
                rs.getString("sale_mode"), money(rs.getLong("price_minor"), rs.wasNull()),
                money(rs.getLong("buy_now_price_minor"), rs.wasNull())), listingId);
        return rows.stream().findFirst();
    }

    @Override
    public Optional<OrderRow> findOrder(UUID orderId) {
        List<OrderRow> rows = jdbc.query(ORDER_SELECT + " where o.id = ?", orderMapper(), orderId);
        return rows.stream().findFirst();
    }

    @Override
    public List<OrderRow> listOrders(UUID userId, boolean seller, String status, int size, int offset) {
        StringBuilder sql = new StringBuilder(ORDER_SELECT)
                .append(" where ").append(seller ? "o.seller_id" : "o.buyer_id").append(" = ?");
        if (status != null) {
            sql.append(" and o.status = ?");
        }
        sql.append(" order by o.created_at desc, o.id desc limit ? offset ?");
        Object[] args = status == null ? new Object[] {userId, size, offset}
                : new Object[] {userId, status, size, offset};
        return jdbc.query(sql.toString(), orderMapper(), args);
    }

    @Override
    public long countOrders(UUID userId, boolean seller, String status) {
        StringBuilder sql = new StringBuilder("select count(*) from marketplace_order o where ")
                .append(seller ? "o.seller_id" : "o.buyer_id").append(" = ?");
        if (status != null) {
            sql.append(" and o.status = ?");
        }
        Long count = status == null ? jdbc.queryForObject(sql.toString(), Long.class, userId)
                : jdbc.queryForObject(sql.toString(), Long.class, userId, status);
        return count == null ? 0 : count;
    }

    @Override
    public boolean hasActiveOrder(UUID listingId) {
        Boolean exists = jdbc.queryForObject("""
                select exists(select 1 from marketplace_order
                              where listing_id = ? and status in ('AWAITING_PAYMENT','PAID','COMPLETED'))
                """, Boolean.class, listingId);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public void insertOrder(UUID id, UUID listingId, UUID buyerId, UUID sellerId, String origin,
            String saleMode, long itemPriceMinor, long feeMinor, long totalMinor, Instant paymentDueAt,
            Instant createdAt) {
        jdbc.update("""
                insert into marketplace_order (id, listing_id, buyer_id, seller_id, origin, sale_mode,
                    item_price_minor, fee_minor, total_minor, payment_due_at, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, listingId, buyerId, sellerId, origin, saleMode, itemPriceMinor, feeMinor,
                totalMinor, timestamp(paymentDueAt), timestamp(createdAt), timestamp(createdAt));
    }

    @Override
    public boolean updateStatus(UUID orderId, String expectedStatus, String newStatus, Instant paidAt,
            Instant completedAt, Instant cancelledAt, String cancelReason) {
        int updated = jdbc.update("""
                update marketplace_order
                set status = ?, paid_at = coalesce(?, paid_at), completed_at = coalesce(?, completed_at),
                    cancelled_at = coalesce(?, cancelled_at), cancel_reason = coalesce(?, cancel_reason),
                    updated_at = now(), version = version + 1
                where id = ? and status = ?
                """, newStatus, timestamp(paidAt), timestamp(completedAt), timestamp(cancelledAt), cancelReason,
                orderId, expectedStatus);
        return updated == 1;
    }

    @Override
    public boolean markListingSold(UUID listingId, Instant soldAt) {
        return jdbc.update("""
                update listing set status = 'SOLD', sold_at = ?, updated_at = ?, version = version + 1
                where id = ? and status = 'ACTIVE'
                """, timestamp(soldAt), timestamp(soldAt), listingId) == 1;
    }

    @Override
    public void deleteOrder(UUID orderId) {
        jdbc.update("DELETE FROM marketplace_order WHERE id = ?", orderId);
    }

    @Override
    public void restoreListing(UUID listingId, boolean auction, Instant now) {
        jdbc.update("""
                update listing
                set status = ?, sold_at = null,
                    expired_at = case when ? then ? else expired_at end,
                    updated_at = ?, version = version + 1
                where id = ? and status = 'SOLD'
                """, auction ? "EXPIRED" : "ACTIVE", auction, timestamp(now), timestamp(now), listingId);
    }

    @Override
    public void insertPayment(UUID orderId, String providerRef, long amountMinor, Instant capturedAt) {
        jdbc.update("""
                insert into payment (order_id, provider, provider_ref, amount_minor, status, captured_at)
                values (?, 'SIMULATED', ?, ?, 'CAPTURED', ?)
                """, orderId, providerRef, amountMinor, timestamp(capturedAt));
    }

    @Override
    public void insertLedger(UUID orderId, String account, String direction, long amountMinor) {
        jdbc.update("""
                insert into ledger_entry (order_id, account, direction, amount_minor)
                values (?, ?, ?, ?)
                """, orderId, account, direction, amountMinor);
    }

    @Override
    public Optional<RatingRow> findRating(UUID orderId) {
        List<RatingRow> rows = jdbc.query("""
                select stars, created_at from order_rating where order_id = ?
                """, (rs, rowNum) -> new RatingRow(rs.getInt("stars"), instant(rs, "created_at")), orderId);
        return rows.stream().findFirst();
    }

    @Override
    public void insertRating(UUID orderId, UUID listingId, UUID buyerId, int stars, Instant createdAt) {
        jdbc.update("""
                insert into order_rating (order_id, listing_id, buyer_id, stars, created_at)
                values (?, ?, ?, ?, ?)
                """, orderId, listingId, buyerId, stars, timestamp(createdAt));
    }

    @Override
    public List<UUID> findExpiredOrderIds(Instant now, int limit) {
        return jdbc.queryForList("""
                select id from marketplace_order
                where status = 'AWAITING_PAYMENT' and payment_due_at <= ?
                order by payment_due_at limit ?
                """, UUID.class, timestamp(now), limit);
    }

    @Override
    public List<UUID> findCompletableOrderIds(Instant cutoff, int limit) {
        return jdbc.queryForList("""
                select id from marketplace_order
                where status = 'PAID' and paid_at <= ?
                order by paid_at limit ?
                """, UUID.class, timestamp(cutoff), limit);
    }

    @Override
    public double ratingAverage(UUID listingId) {
        Double average = jdbc.queryForObject("""
                select coalesce(avg(stars), 0) from order_rating where listing_id = ?
                """, Double.class, listingId);
        return average == null ? 0 : average;
    }

    @Override
    public int ratingCount(UUID listingId) {
        Integer count = jdbc.queryForObject("""
                select count(*) from order_rating where listing_id = ?
                """, Integer.class, listingId);
        return count == null ? 0 : count;
    }

    private static RowMapper<OrderRow> orderMapper() {
        return (rs, rowNum) -> new OrderRow(rs.getObject("id", UUID.class),
                rs.getObject("listing_id", UUID.class), rs.getString("title"),
                rs.getObject("buyer_id", UUID.class), rs.getString("buyer_name"),
                rs.getObject("seller_id", UUID.class), rs.getString("seller_name"),
                rs.getString("seller_email"), rs.getString("seller_phone"), rs.getString("buyer_email"),
                rs.getString("buyer_phone"), rs.getString("buyer_status"), rs.getString("seller_status"),
                rs.getString("origin"),
                rs.getString("sale_mode"), Money.eur(rs.getLong("item_price_minor")),
                Money.eur(rs.getLong("fee_minor")), Money.eur(rs.getLong("total_minor")),
                rs.getString("status"), instant(rs, "payment_due_at"), instant(rs, "paid_at"),
                instant(rs, "completed_at"), instant(rs, "created_at"), payment(rs), rating(rs));
    }

    private static PaymentRow payment(ResultSet rs) throws SQLException {
        String provider = rs.getString("provider");
        return provider == null ? null : new PaymentRow(provider, rs.getString("payment_status"),
                instant(rs, "captured_at"));
    }

    private static RatingRow rating(ResultSet rs) throws SQLException {
        int stars = rs.getInt("stars");
        return rs.wasNull() ? null : new RatingRow(stars, instant(rs, "rated_at"));
    }

    private static Money money(long amountMinor, boolean wasNull) {
        return wasNull ? null : Money.eur(amountMinor);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
