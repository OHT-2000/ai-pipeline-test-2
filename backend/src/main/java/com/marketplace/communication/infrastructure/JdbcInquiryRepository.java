package com.marketplace.communication.infrastructure;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.InquiryRepository;
import com.marketplace.communication.domain.ListingInquiryInfo;
import com.marketplace.communication.domain.Message;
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
 * PostgreSQL adapter for inquiry threads and messages (FEAT-009).
 */
@Repository
public class JdbcInquiryRepository implements InquiryRepository {

    private static final String THREAD_SELECT = """
            select t.id, t.listing_id, l.title as listing_title,
                   t.buyer_id, b.display_name as buyer_display_name, b.city as buyer_city,
                   t.seller_id, s.display_name as seller_display_name, s.city as seller_city,
                   t.status, t.last_message_at, t.created_at, t.closed_at
            from inquiry_thread t
            join listing l on l.id = t.listing_id
            join app_user b on b.id = t.buyer_id
            join app_user s on s.id = t.seller_id
            """;

    private final JdbcTemplate jdbc;

    public JdbcInquiryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ListingInquiryInfo> findListing(UUID listingId) {
        return jdbc.query("""
                select id, seller_id, status, title from listing where id = ?
                """, (rs, rowNum) -> new ListingInquiryInfo(rs.getObject("id", UUID.class),
                rs.getObject("seller_id", UUID.class), rs.getString("status"), rs.getString("title")),
                listingId).stream().findFirst();
    }

    @Override
    public Optional<Inquiry> findThread(UUID threadId) {
        return jdbc.query(THREAD_SELECT + " where t.id = ?", threadMapper(), threadId).stream().findFirst();
    }

    @Override
    public Optional<Inquiry> findThread(UUID listingId, UUID buyerId) {
        return jdbc.query(THREAD_SELECT + " where t.listing_id = ? and t.buyer_id = ?", threadMapper(),
                listingId, buyerId).stream().findFirst();
    }

    @Override
    public List<Inquiry> listThreads(UUID userId, boolean seller, int size, int offset) {
        String column = seller ? "t.seller_id" : "t.buyer_id";
        return jdbc.query(THREAD_SELECT + " where " + column
                + " = ? order by t.last_message_at desc, t.id desc limit ? offset ?", threadMapper(),
                userId, size, offset);
    }

    @Override
    public long countThreads(UUID userId, boolean seller) {
        String column = seller ? "t.seller_id" : "t.buyer_id";
        Long count = jdbc.queryForObject("select count(*) from inquiry_thread t where " + column + " = ?",
                Long.class, userId);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<UUID> insertThread(UUID listingId, UUID buyerId, UUID sellerId, Instant now) {
        return jdbc.query("""
                insert into inquiry_thread (listing_id, buyer_id, seller_id, status, last_message_at,
                                            created_at, updated_at)
                values (?, ?, ?, 'OPEN', ?, ?, ?)
                on conflict (listing_id, buyer_id) do nothing
                returning id
                """, (rs, rowNum) -> rs.getObject("id", UUID.class),
                listingId, buyerId, sellerId, timestamp(now), timestamp(now), timestamp(now))
                .stream().findFirst();
    }

    @Override
    public List<Message> findMessages(UUID threadId) {
        return jdbc.query("""
                select m.id, m.thread_id, m.sender_id, u.display_name as sender_display_name, m.body,
                       m.created_at
                from inquiry_message m
                join app_user u on u.id = m.sender_id
                where m.thread_id = ? and m.deleted_at is null
                order by m.created_at asc, m.id asc
                """, messageMapper(), threadId);
    }

    @Override
    public void insertMessage(UUID id, UUID threadId, UUID senderId, String body, Instant createdAt) {
        jdbc.update("""
                insert into inquiry_message (id, thread_id, sender_id, body, created_at)
                values (?, ?, ?, ?, ?)
                """, id, threadId, senderId, body, timestamp(createdAt));
    }

    @Override
    public boolean touchThread(UUID threadId, Instant now) {
        return jdbc.update("""
                update inquiry_thread
                set last_message_at = ?, updated_at = ?, version = version + 1
                where id = ? and status = 'OPEN'
                """, timestamp(now), timestamp(now), threadId) == 1;
    }

    @Override
    public boolean closeThread(UUID threadId, Instant now) {
        return jdbc.update("""
                update inquiry_thread
                set status = 'CLOSED', closed_at = ?, updated_at = ?, version = version + 1
                where id = ? and status = 'OPEN'
                """, timestamp(now), timestamp(now), threadId) == 1;
    }

    private static RowMapper<Inquiry> threadMapper() {
        return (rs, rowNum) -> new Inquiry(rs.getObject("id", UUID.class),
                rs.getObject("listing_id", UUID.class), rs.getString("listing_title"),
                rs.getObject("buyer_id", UUID.class), rs.getString("buyer_display_name"),
                rs.getString("buyer_city"), rs.getObject("seller_id", UUID.class),
                rs.getString("seller_display_name"), rs.getString("seller_city"), rs.getString("status"),
                instant(rs, "last_message_at"), instant(rs, "created_at"), instant(rs, "closed_at"));
    }

    private static RowMapper<Message> messageMapper() {
        return (rs, rowNum) -> new Message(rs.getObject("id", UUID.class),
                rs.getObject("thread_id", UUID.class), rs.getObject("sender_id", UUID.class),
                rs.getString("sender_display_name"), rs.getString("body"), instant(rs, "created_at"));
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
