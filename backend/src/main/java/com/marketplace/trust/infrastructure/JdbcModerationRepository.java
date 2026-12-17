package com.marketplace.trust.infrastructure;

import com.marketplace.trust.domain.CommentTarget;
import com.marketplace.trust.domain.ListingTarget;
import com.marketplace.trust.domain.ModerationAction;
import com.marketplace.trust.domain.ModerationActionType;
import com.marketplace.trust.domain.ModerationRepository;
import com.marketplace.trust.domain.ModerationTargetType;
import com.marketplace.trust.domain.ReasonCode;
import com.marketplace.trust.domain.Report;
import com.marketplace.trust.domain.ReportStatus;
import com.marketplace.trust.domain.UserTarget;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for reports, moderation actions and their cascades (DB-019, DB-020).
 */
@Repository
public class JdbcModerationRepository implements ModerationRepository {

    private static final String REPORT_COLUMNS = """
            r.id, r.listing_id, l.title AS listing_title, l.status AS listing_status, l.seller_id,
            seller.display_name AS seller_display_name, seller.status AS seller_status, r.reporter_id,
            reporter.display_name AS reporter_display_name, r.reason_code, r.details, r.status,
            r.resolved_by, r.resolved_at, r.created_at
            """;

    private static final String REPORT_FROM = """
            FROM report r
            JOIN listing l ON l.id = r.listing_id
            JOIN app_user seller ON seller.id = l.seller_id
            JOIN app_user reporter ON reporter.id = r.reporter_id
            """;

    private static final String ACTION_COLUMNS = """
            a.id, a.moderator_id, u.display_name AS actor_display_name, a.action, a.target_type,
            a.target_id, a.reason_code, a.notes, a.created_at
            """;

    private static final String ACTION_FROM = """
            FROM moderation_action a JOIN app_user u ON u.id = a.moderator_id
            """;

    private final JdbcTemplate jdbc;

    public JdbcModerationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ListingTarget> lockListing(UUID listingId) {
        // Follow the auction-then-listing lock order used by bidding (FEAT-007) before touching either row.
        jdbc.queryForList("SELECT listing_id FROM auction WHERE listing_id = ? FOR UPDATE", UUID.class,
                listingId);
        return jdbc.query("""
                SELECT l.id, l.seller_id, l.status, l.suspended_reason_code, l.sold_at, l.expired_at,
                       a.status AS auction_status, a.starts_at AS auction_starts_at,
                       a.ends_at AS auction_ends_at
                FROM listing l LEFT JOIN auction a ON a.listing_id = l.id
                WHERE l.id = ? FOR UPDATE OF l
                """, listingMapper(), listingId).stream().findFirst();
    }

    @Override
    public Optional<ListingTarget> findListing(UUID listingId) {
        return jdbc.query("""
                SELECT l.id, l.seller_id, l.status, l.suspended_reason_code, l.sold_at, l.expired_at,
                       a.status AS auction_status, a.starts_at AS auction_starts_at,
                       a.ends_at AS auction_ends_at
                FROM listing l LEFT JOIN auction a ON a.listing_id = l.id
                WHERE l.id = ?
                """, listingMapper(), listingId).stream().findFirst();
    }

    @Override
    public boolean hasOpenReport(UUID listingId, UUID reporterId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM report
                WHERE listing_id = ? AND reporter_id = ? AND status = 'OPEN'
                """, Long.class, listingId, reporterId);
        return count != null && count > 0;
    }

    @Override
    public Optional<UUID> insertReport(UUID listingId, UUID reporterId, ReasonCode reasonCode,
            String details, Instant now) {
        UUID id = UUID.randomUUID();
        return jdbc.query("""
                INSERT INTO report (id, listing_id, reporter_id, reason_code, details, status, created_at)
                VALUES (?, ?, ?, ?, ?, 'OPEN', ?)
                ON CONFLICT (listing_id, reporter_id) WHERE status = 'OPEN' DO NOTHING
                RETURNING id
                """, (rs, row) -> rs.getObject("id", UUID.class), id, listingId, reporterId,
                reasonCode.name(), details, timestamp(now)).stream().findFirst();
    }

    @Override
    public List<Report> findReports(String status, int size, int offset) {
        // Open reports are worked oldest first; resolved history is read newest first.
        String order = "OPEN".equals(status) ? "r.created_at ASC, r.id ASC" : "r.created_at DESC, r.id DESC";
        return jdbc.query("SELECT " + REPORT_COLUMNS + REPORT_FROM
                + " WHERE r.status = ? ORDER BY " + order + " LIMIT ? OFFSET ?",
                reportMapper(), status, size, offset);
    }

    @Override
    public long countReports(String status) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM report WHERE status = ?", Long.class, status);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Report> findReport(UUID reportId) {
        return jdbc.query("SELECT " + REPORT_COLUMNS + REPORT_FROM + " WHERE r.id = ?", reportMapper(),
                reportId).stream().findFirst();
    }

    @Override
    public Optional<Report> lockReport(UUID reportId) {
        return jdbc.query("SELECT " + REPORT_COLUMNS + REPORT_FROM + " WHERE r.id = ? FOR UPDATE OF r",
                reportMapper(), reportId).stream().findFirst();
    }

    @Override
    public boolean resolveReport(UUID reportId, ReportStatus status, UUID resolvedBy, Instant now) {
        return jdbc.update("""
                UPDATE report SET status = ?, resolved_by = ?, resolved_at = ?
                WHERE id = ? AND status = 'OPEN'
                """, status.name(), resolvedBy, timestamp(now), reportId) == 1;
    }

    @Override
    public long countReportsByReporterSince(UUID reporterId, Instant since) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM report WHERE reporter_id = ? AND created_at >= ?
                """, Long.class, reporterId, timestamp(since));
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Instant> earliestReportSince(UUID reporterId, Instant since) {
        return jdbc.query("""
                SELECT min(created_at) AS earliest FROM report WHERE reporter_id = ? AND created_at >= ?
                """, (rs, row) -> instant(rs, "earliest"), reporterId, timestamp(since))
                .stream().filter(value -> value != null).findFirst();
    }

    @Override
    public boolean suspendListing(UUID listingId, String reasonCode, Instant now) {
        return jdbc.update("""
                UPDATE listing SET status = 'SUSPENDED', suspended_reason_code = ?, updated_at = ?,
                    version = version + 1
                WHERE id = ? AND status IN ('ACTIVE', 'SOLD', 'EXPIRED')
                """, reasonCode, timestamp(now), listingId) == 1;
    }

    @Override
    public boolean restoreListing(UUID listingId, String status, Instant now) {
        return jdbc.update("""
                UPDATE listing SET status = ?, suspended_reason_code = NULL, updated_at = ?,
                    version = version + 1
                WHERE id = ? AND status = 'SUSPENDED'
                """, status, timestamp(now), listingId) == 1;
    }

    @Override
    public boolean cancelAuction(UUID listingId, Instant now) {
        return jdbc.update("""
                UPDATE auction SET status = 'CANCELLED', current_high_bid_id = NULL, bid_count = 0,
                    updated_at = ?, version = version + 1
                WHERE listing_id = ? AND status IN ('SCHEDULED', 'OPEN')
                """, timestamp(now), listingId) == 1;
    }

    @Override
    public boolean reopenAuction(UUID listingId, String status, Instant now) {
        return jdbc.update("""
                UPDATE auction SET status = ?, updated_at = ?, version = version + 1
                WHERE listing_id = ? AND status = 'CANCELLED'
                """, status, timestamp(now), listingId) == 1;
    }

    @Override
    public void markActiveBidsLost(UUID listingId) {
        jdbc.update("UPDATE bid SET status = 'LOST' WHERE listing_id = ? AND status = 'ACTIVE'", listingId);
    }

    @Override
    public Optional<UserTarget> lockUser(UUID userId) {
        List<UserTarget> users = jdbc.query("""
                SELECT u.id, u.display_name, u.status,
                       COALESCE((SELECT array_to_string(array_agg(r.role ORDER BY r.role), ',')
                                 FROM user_role r WHERE r.user_id = u.id), '') AS roles
                FROM app_user u WHERE u.id = ? FOR UPDATE OF u
                """, (rs, row) -> new UserTarget(rs.getObject("id", UUID.class),
                rs.getString("display_name"), rs.getString("status"), roles(rs.getString("roles"))), userId);
        return users.stream().findFirst();
    }

    @Override
    public boolean suspendUser(UUID userId, Instant now) {
        return jdbc.update("""
                UPDATE app_user SET status = 'SUSPENDED', updated_at = ?, version = version + 1
                WHERE id = ? AND status = 'ACTIVE'
                """, timestamp(now), userId) == 1;
    }

    @Override
    public boolean unsuspendUser(UUID userId, Instant now) {
        return jdbc.update("""
                UPDATE app_user SET status = 'ACTIVE', updated_at = ?, version = version + 1
                WHERE id = ? AND status = 'SUSPENDED'
                """, timestamp(now), userId) == 1;
    }

    @Override
    public List<UUID> activeListings(UUID sellerId) {
        return jdbc.queryForList("SELECT id FROM listing WHERE seller_id = ? AND status = 'ACTIVE'",
                UUID.class, sellerId);
    }

    @Override
    public Optional<CommentTarget> findComment(UUID commentId) {
        return jdbc.query("""
                SELECT id, listing_id, author_id, deleted_at FROM listing_comment WHERE id = ?
                """, (rs, row) -> new CommentTarget(rs.getObject("id", UUID.class),
                rs.getObject("listing_id", UUID.class), rs.getObject("author_id", UUID.class),
                instant(rs, "deleted_at")), commentId).stream().findFirst();
    }

    @Override
    public boolean softDeleteComment(UUID commentId, UUID deletedBy, Instant now) {
        return jdbc.update("""
                UPDATE listing_comment SET deleted_at = ?, deleted_by = ?
                WHERE id = ? AND deleted_at IS NULL
                """, timestamp(now), deletedBy, commentId) == 1;
    }

    @Override
    public void insertAction(ModerationAction action) {
        jdbc.update("""
                INSERT INTO moderation_action (id, moderator_id, action, target_type, target_id,
                    reason_code, notes, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, action.id(), action.actorId(), action.action().name(),
                action.targetType().name(), action.targetId(),
                action.reasonCode() == null ? null : action.reasonCode().name(), action.notes(),
                timestamp(action.createdAt()));
    }

    @Override
    public List<ModerationAction> findActions(ModerationTargetType targetType, UUID targetId, int size,
            int offset) {
        List<Object> args = new ArrayList<>();
        String where = actionFilter(targetType, targetId, args);
        args.add(size);
        args.add(offset);
        return jdbc.query("SELECT " + ACTION_COLUMNS + ACTION_FROM + where
                + " ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?", actionMapper(), args.toArray());
    }

    @Override
    public long countActions(ModerationTargetType targetType, UUID targetId) {
        List<Object> args = new ArrayList<>();
        String where = actionFilter(targetType, targetId, args);
        Long count = jdbc.queryForObject("SELECT count(*) " + ACTION_FROM + where, Long.class,
                args.toArray());
        return count == null ? 0 : count;
    }

    private static String actionFilter(ModerationTargetType targetType, UUID targetId, List<Object> args) {
        StringBuilder where = new StringBuilder("WHERE 1 = 1");
        if (targetType != null) {
            where.append(" AND a.target_type = ?");
            args.add(targetType.name());
        }
        if (targetId != null) {
            where.append(" AND a.target_id = ?");
            args.add(targetId);
        }
        return where.toString();
    }

    private static List<String> roles(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return List.of(value.split(","));
    }

    private RowMapper<Report> reportMapper() {
        return (rs, row) -> new Report(rs.getObject("id", UUID.class), rs.getObject("listing_id", UUID.class),
                rs.getString("listing_title"), rs.getString("listing_status"),
                rs.getObject("seller_id", UUID.class), rs.getString("seller_display_name"),
                rs.getString("seller_status"), rs.getObject("reporter_id", UUID.class),
                rs.getString("reporter_display_name"),
                ReasonCode.fromWire(rs.getString("reason_code")).orElse(ReasonCode.OTHER),
                rs.getString("details"), ReportStatus.valueOf(rs.getString("status")),
                rs.getObject("resolved_by", UUID.class), instant(rs, "resolved_at"),
                instant(rs, "created_at"));
    }

    private RowMapper<ListingTarget> listingMapper() {
        return (rs, row) -> new ListingTarget(rs.getObject("id", UUID.class),
                rs.getObject("seller_id", UUID.class), rs.getString("status"),
                rs.getString("suspended_reason_code"), instant(rs, "sold_at"), instant(rs, "expired_at"),
                rs.getString("auction_status"), instant(rs, "auction_starts_at"),
                instant(rs, "auction_ends_at"));
    }

    private RowMapper<ModerationAction> actionMapper() {
        return (rs, row) -> new ModerationAction(rs.getObject("id", UUID.class),
                rs.getObject("moderator_id", UUID.class), rs.getString("actor_display_name"),
                ModerationActionType.valueOf(rs.getString("action")),
                ModerationTargetType.valueOf(rs.getString("target_type")),
                rs.getObject("target_id", UUID.class),
                ReasonCode.fromWire(rs.getString("reason_code")).orElse(null), rs.getString("notes"),
                instant(rs, "created_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
