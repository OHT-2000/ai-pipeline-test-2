package com.marketplace.privacy.infrastructure;

import com.marketplace.privacy.domain.AnonymizationPlan;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import com.marketplace.privacy.domain.PrivacyRequestStatus;
import com.marketplace.privacy.domain.PrivacyRequestType;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * JDBC adapter for privacy requests, export assembly and anonymization (DB-025, DB-028, DB-029).
 */
@Repository
public class JdbcPrivacyRepository implements PrivacyRepository {

    private static final String REQUEST_COLUMNS = """
            id, user_id, type, status, requested_at, completed_at, cancelled_at, grace_ends_at,
            deferral_reason, deferred_until, archive_path, archive_expires_at, updated_at
            """;

    private static final RowMapper<PrivacyRequest> REQUEST_MAPPER = JdbcPrivacyRepository::mapRequest;

    private final JdbcTemplate jdbc;

    public JdbcPrivacyRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID insertRequest(UUID userId, PrivacyRequestType type, PrivacyRequestStatus status,
            Instant requestedAt, Instant graceEndsAt, String deferralReason, Instant deferredUntil) {
        return jdbc.queryForObject("""
                INSERT INTO privacy_request (user_id, type, status, requested_at, grace_ends_at,
                    deferral_reason, deferred_until, status_updated_at, updated_at)
                VALUES (?::uuid, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, text(userId), type.name(), status.name(), timestamp(requestedAt),
                timestamp(graceEndsAt), deferralReason, timestamp(deferredUntil), timestamp(requestedAt),
                timestamp(requestedAt));
    }

    @Override
    public Optional<PrivacyRequest> findRequest(UUID id) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + " FROM privacy_request WHERE id = ?::uuid",
                REQUEST_MAPPER, text(id)).stream().findFirst();
    }

    @Override
    public Optional<PrivacyRequest> findOpenRequest(UUID userId, PrivacyRequestType type) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + """
                 FROM privacy_request
                WHERE user_id = ?::uuid AND type = ? AND status IN ('REQUESTED','DEFERRED')
                ORDER BY requested_at DESC
                LIMIT 1
                """, REQUEST_MAPPER, text(userId), type.name()).stream().findFirst();
    }

    @Override
    public Optional<PrivacyRequest> findLatestExportRequest(UUID userId) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + """
                 FROM privacy_request
                WHERE user_id = ?::uuid AND type = 'EXPORT'
                ORDER BY requested_at DESC
                LIMIT 1
                """, REQUEST_MAPPER, text(userId)).stream().findFirst();
    }

    @Override
    public List<PrivacyRequest> findRequestsByUser(UUID userId) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + """
                 FROM privacy_request
                WHERE user_id = ?::uuid
                ORDER BY requested_at DESC, id DESC
                """, REQUEST_MAPPER, text(userId));
    }

    @Override
    public List<PrivacyRequest> findDueErasureRequests(Instant now, int limit) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + """
                 FROM privacy_request
                WHERE type = 'ERASURE' AND status IN ('REQUESTED','DEFERRED') AND grace_ends_at <= ?
                ORDER BY requested_at, id
                LIMIT ?
                """, REQUEST_MAPPER, timestamp(now), limit);
    }

    @Override
    public boolean markCompleted(UUID id, Instant completedAt) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET status = 'COMPLETED', completed_at = ?, status_updated_at = ?, updated_at = ?,
                       version = version + 1
                 WHERE id = ?::uuid AND status IN ('REQUESTED','DEFERRED')
                """, timestamp(completedAt), timestamp(completedAt), timestamp(completedAt),
                text(id)) == 1;
    }

    @Override
    public boolean markCancelled(UUID id, Instant at) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET status = 'CANCELLED', cancelled_at = ?, status_updated_at = ?, updated_at = ?,
                       version = version + 1
                 WHERE id = ?::uuid AND status IN ('REQUESTED','DEFERRED')
                """, timestamp(at), timestamp(at), timestamp(at), text(id)) == 1;
    }

    @Override
    public boolean markDeferred(UUID id, String reason, Instant deferredUntil, Instant at) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET status = 'DEFERRED', deferral_reason = ?, deferred_until = ?, status_updated_at = ?,
                       updated_at = ?, version = version + 1
                 WHERE id = ?::uuid AND status = 'REQUESTED'
                """, reason, timestamp(deferredUntil), timestamp(at), timestamp(at), text(id)) == 1;
    }

    @Override
    public boolean attachArchive(UUID id, String archivePath, Instant expiresAt, Instant completedAt,
            Instant updatedAt) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET archive_path = ?, archive_expires_at = ?, status = 'COMPLETED', completed_at = ?,
                       status_updated_at = ?, updated_at = ?, version = version + 1
                 WHERE id = ?::uuid AND status = 'REQUESTED'
                """, archivePath, timestamp(expiresAt), timestamp(completedAt), timestamp(updatedAt),
                timestamp(updatedAt), text(id)) == 1;
    }

    @Override
    public List<PrivacyRequest> findExpiredExportArchives(Instant now, int limit) {
        return jdbc.query("SELECT " + REQUEST_COLUMNS + """
                 FROM privacy_request
                WHERE type = 'EXPORT' AND archive_path IS NOT NULL AND archive_expires_at <= ?
                ORDER BY archive_expires_at, id
                LIMIT ?
                """, REQUEST_MAPPER, timestamp(now), limit);
    }

    @Override
    public boolean clearArchive(UUID id, Instant at) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET archive_path = NULL, archive_expires_at = NULL, updated_at = ?, version = version + 1
                 WHERE id = ?::uuid AND archive_path IS NOT NULL
                """, timestamp(at), text(id)) == 1;
    }

    @Override
    public List<PrivacyRequest> findRequestsPage(PrivacyRequestType type, PrivacyRequestStatus status,
            int page, int size) {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT " + REQUEST_COLUMNS + " FROM privacy_request WHERE 1 = 1"
                + filters(type, status, args)
                + " ORDER BY requested_at DESC, id DESC LIMIT ? OFFSET ?";
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(sql, REQUEST_MAPPER, args.toArray());
    }

    @Override
    public long countRequests(PrivacyRequestType type, PrivacyRequestStatus status) {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT count(*) FROM privacy_request WHERE 1 = 1" + filters(type, status, args);
        Long count = jdbc.queryForObject(sql, Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public boolean updateStatus(UUID id, PrivacyRequestStatus from, PrivacyRequestStatus to, Instant at) {
        if (to == PrivacyRequestStatus.COMPLETED) {
            return jdbc.update("""
                    UPDATE privacy_request
                       SET status = 'COMPLETED', completed_at = ?, status_updated_at = ?, updated_at = ?,
                           version = version + 1
                     WHERE id = ?::uuid AND status = ?
                    """, timestamp(at), timestamp(at), timestamp(at), text(id), from.name()) == 1;
        }
        return jdbc.update("""
                UPDATE privacy_request
                   SET status = 'CANCELLED', cancelled_at = ?, status_updated_at = ?, updated_at = ?,
                       version = version + 1
                 WHERE id = ?::uuid AND status = ?
                """, timestamp(at), timestamp(at), timestamp(at), text(id), from.name()) == 1;
    }

    @Override
    public void insertAudit(UUID actorId, String actorRoles, String action, String targetType,
            UUID targetId, String metadata, Instant at) {
        jdbc.update("""
                INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, metadata,
                    created_at)
                VALUES (?::uuid, ?, ?, ?, ?::uuid, ?::jsonb, ?)
                """, text(actorId), actorRoles, action, targetType, text(targetId), metadata, timestamp(at));
    }

    @Override
    public Optional<AccountState> lockAccount(UUID userId) {
        return jdbc.query("""
                SELECT id, status, contact_sharing_enabled FROM app_user WHERE id = ?::uuid FOR UPDATE
                """, (rs, rowNum) -> new AccountState(rs.getObject("id", UUID.class),
                rs.getString("status"), rs.getBoolean("contact_sharing_enabled")),
                text(userId)).stream().findFirst();
    }

    @Override
    public boolean markPendingDeletion(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE app_user
                   SET status = 'PENDING_DELETION', updated_at = ?, version = version + 1
                 WHERE id = ?::uuid AND status = 'ACTIVE'
                """, timestamp(at), text(userId)) == 1;
    }

    @Override
    public boolean restoreActive(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE app_user
                   SET status = 'ACTIVE', updated_at = ?, version = version + 1
                 WHERE id = ?::uuid AND status = 'PENDING_DELETION'
                """, timestamp(at), text(userId)) == 1;
    }

    @Override
    public void invalidateSessionsBefore(UUID userId, Instant cutoff) {
        jdbc.update("UPDATE app_user SET session_invalid_before = ? WHERE id = ?::uuid",
                timestamp(cutoff), text(userId));
    }

    @Override
    public boolean hasPaidObligations(UUID userId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM marketplace_order
                     WHERE status = 'PAID' AND (buyer_id = ?::uuid OR seller_id = ?::uuid)
                )
                """, Boolean.class, text(userId), text(userId));
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean hasOpenAuctions(UUID userId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM auction a JOIN listing l ON l.id = a.listing_id
                     WHERE l.seller_id = ?::uuid AND a.status IN ('SCHEDULED','OPEN')
                )
                """, Boolean.class, text(userId));
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean isLastActiveAdmin(UUID userId) {
        Boolean lastAdmin = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM user_role WHERE user_id = ?::uuid AND role = 'ADMIN')
                   AND NOT EXISTS (
                       SELECT 1 FROM user_role r JOIN app_user u ON u.id = r.user_id
                        WHERE r.role = 'ADMIN' AND u.status = 'ACTIVE' AND u.id <> ?::uuid
                   )
                """, Boolean.class, text(userId), text(userId));
        return Boolean.TRUE.equals(lastAdmin);
    }

    @Override
    public int cancelAwaitingPaymentOrders(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE marketplace_order
                   SET status = 'CANCELLED', cancelled_at = ?, cancel_reason = 'ACCOUNT_ERASURE',
                       updated_at = ?, version = version + 1
                 WHERE status = 'AWAITING_PAYMENT' AND (buyer_id = ?::uuid OR seller_id = ?::uuid)
                """, timestamp(at), timestamp(at), text(userId), text(userId));
    }

    @Override
    public int archiveListings(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE listing
                   SET status = 'ARCHIVED', archived_at = ?, updated_at = ?, version = version + 1
                 WHERE seller_id = ?::uuid AND status IN ('DRAFT','ACTIVE','SUSPENDED','EXPIRED')
                """, timestamp(at), timestamp(at), text(userId));
    }

    @Override
    public List<String> detachListingImages(UUID userId) {
        List<String> paths = jdbc.queryForList("""
                SELECT mu.storage_path
                  FROM listing_image li
                  JOIN listing l ON l.id = li.listing_id
                  JOIN media_upload mu ON mu.id = li.media_id
                 WHERE l.seller_id = ?::uuid
                """, String.class, text(userId));
        jdbc.update("""
                UPDATE media_upload SET status = 'DELETED'
                 WHERE owner_id = ?::uuid AND status <> 'DELETED'
                """, text(userId));
        jdbc.update("""
                DELETE FROM listing_image
                 WHERE listing_id IN (SELECT id FROM listing WHERE seller_id = ?::uuid)
                """, text(userId));
        return paths;
    }

    @Override
    public List<PendingMedia> findPendingMediaDeletions(int limit) {
        return jdbc.query("""
                SELECT mu.id, mu.storage_path
                  FROM media_upload mu JOIN app_user u ON u.id = mu.owner_id
                 WHERE mu.status = 'DELETED' AND u.status = 'DELETED'
                 ORDER BY mu.created_at
                 LIMIT ?
                """, (rs, rowNum) -> new PendingMedia(rs.getObject("id", UUID.class),
                rs.getString("storage_path")), limit);
    }

    @Override
    public void deleteMediaRow(UUID mediaId) {
        jdbc.update("""
                DELETE FROM media_upload
                 WHERE id = ?::uuid AND NOT EXISTS (SELECT 1 FROM listing_image WHERE media_id = ?::uuid)
                """, text(mediaId), text(mediaId));
    }

    @Override
    public int deleteRoles(UUID userId) {
        return jdbc.update("DELETE FROM user_role WHERE user_id = ?::uuid", text(userId));
    }

    @Override
    public int deleteRefreshTokens(UUID userId) {
        return jdbc.update("DELETE FROM refresh_token WHERE user_id = ?::uuid", text(userId));
    }

    @Override
    public int revokeAllRefreshTokens(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE refresh_token SET revoked_at = ?
                 WHERE user_id = ?::uuid AND revoked_at IS NULL
                """, timestamp(at), text(userId));
    }

    @Override
    public int deleteResetTokens(UUID userId) {
        return jdbc.update("DELETE FROM password_reset_token WHERE user_id = ?::uuid", text(userId));
    }

    @Override
    public int softDeleteComments(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE listing_comment SET deleted_at = ?, deleted_by = ?::uuid
                 WHERE author_id = ?::uuid AND deleted_at IS NULL
                """, timestamp(at), text(userId), text(userId));
    }

    @Override
    public int softDeleteInquiryMessages(UUID userId, Instant at) {
        return jdbc.update("""
                UPDATE inquiry_message SET deleted_at = ?, deleted_by = ?::uuid
                 WHERE sender_id = ?::uuid AND deleted_at IS NULL
                """, timestamp(at), text(userId), text(userId));
    }

    @Override
    public void anonymizeAccount(AnonymizationPlan plan) {
        jdbc.update("""
                UPDATE app_user
                   SET email = ?, display_name = ?, password_hash = NULL, phone_e164 = NULL, city = NULL,
                       contact_sharing_enabled = false, contact_sharing_updated_at = ?, status = 'DELETED',
                       anonymized_at = ?, updated_at = ?, version = version + 1
                 WHERE id = ?::uuid
                """, plan.email(), plan.displayName(), timestamp(plan.anonymizedAt()),
                timestamp(plan.anonymizedAt()), timestamp(plan.anonymizedAt()), text(plan.userId()));
    }

    @Override
    public Map<String, Object> exportProfile(UUID userId) {
        List<Map<String, Object>> rows = rows("""
                SELECT id, email::text AS email, display_name, phone_e164, city,
                       contact_sharing_enabled, status, created_at, updated_at, anonymized_at
                  FROM app_user WHERE id = ?::uuid
                """, text(userId));
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    @Override
    public List<Map<String, Object>> exportConsents(UUID userId) {
        return rows("""
                SELECT consent_type, document_version, granted_at, revoked_at, source
                  FROM consent_record WHERE user_id = ?::uuid ORDER BY granted_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportListings(UUID userId) {
        return rows("""
                SELECT id, title, description, condition, sale_mode, status, price_minor, currency,
                       created_at, published_at, archived_at, sold_at, expired_at
                  FROM listing WHERE seller_id = ?::uuid ORDER BY created_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportBids(UUID userId) {
        return rows("""
                SELECT id, listing_id, amount_minor, status, placed_at
                  FROM bid WHERE bidder_id = ?::uuid ORDER BY placed_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportOrders(UUID userId) {
        return rows("""
                SELECT id, listing_id, buyer_id, seller_id, origin, sale_mode, item_price_minor, fee_minor,
                       total_minor, currency, status, payment_due_at, paid_at, completed_at, cancelled_at,
                       created_at
                  FROM marketplace_order
                 WHERE buyer_id = ?::uuid OR seller_id = ?::uuid
                 ORDER BY created_at
                """, text(userId), text(userId));
    }

    @Override
    public List<Map<String, Object>> exportPayments(UUID userId) {
        return rows("""
                SELECT p.id, p.order_id, p.provider, p.amount_minor, p.status, p.captured_at
                  FROM payment p JOIN marketplace_order o ON o.id = p.order_id
                 WHERE o.buyer_id = ?::uuid OR o.seller_id = ?::uuid
                 ORDER BY p.created_at
                """, text(userId), text(userId));
    }

    @Override
    public List<Map<String, Object>> exportRatings(UUID userId) {
        return rows("""
                SELECT order_id, listing_id, stars, created_at
                  FROM order_rating WHERE buyer_id = ?::uuid ORDER BY created_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportComments(UUID userId) {
        return rows("""
                SELECT id, listing_id, body, created_at, edited_at, deleted_at
                  FROM listing_comment WHERE author_id = ?::uuid ORDER BY created_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportInquiryThreads(UUID userId) {
        return rows("""
                SELECT id, listing_id, status, last_message_at, created_at
                  FROM inquiry_thread
                 WHERE buyer_id = ?::uuid OR seller_id = ?::uuid
                 ORDER BY created_at
                """, text(userId), text(userId));
    }

    @Override
    public List<Map<String, Object>> exportInquiryMessages(UUID userId) {
        return rows("""
                SELECT id, thread_id, body, created_at, deleted_at
                  FROM inquiry_message WHERE sender_id = ?::uuid ORDER BY created_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportReports(UUID userId) {
        return rows("""
                SELECT id, listing_id, reason_code, details, status, created_at
                  FROM report WHERE reporter_id = ?::uuid ORDER BY created_at
                """, text(userId));
    }

    @Override
    public List<Map<String, Object>> exportAuditEntries(UUID userId) {
        return rows("""
                SELECT action, target_type, target_id, reason_code, metadata::text AS metadata, created_at
                  FROM audit_log
                 WHERE actor_id = ?::uuid OR (target_type = 'USER' AND target_id = ?::uuid)
                 ORDER BY created_at
                """, text(userId), text(userId));
    }

    @Override
    public int deleteExpiredRefreshTokens(Instant cutoff) {
        return jdbc.update("DELETE FROM refresh_token WHERE expires_at < ?", timestamp(cutoff));
    }

    @Override
    public int deleteOldLoginAttempts(Instant cutoff) {
        return jdbc.update("DELETE FROM login_attempt WHERE attempted_at < ?", timestamp(cutoff));
    }

    @Override
    public int deleteOldIdempotencyKeys(Instant cutoff) {
        return jdbc.update("DELETE FROM idempotency_key WHERE created_at < ?", timestamp(cutoff));
    }

    @Override
    public int deleteOldMetrics(LocalDate cutoff) {
        return jdbc.update("DELETE FROM metric_daily WHERE stat_date < ?", java.sql.Date.valueOf(cutoff));
    }

    @Override
    public int deleteOldBannerStats(LocalDate cutoff) {
        return jdbc.update("DELETE FROM banner_daily_stat WHERE stat_date < ?", java.sql.Date.valueOf(cutoff));
    }

    private static String filters(PrivacyRequestType type, PrivacyRequestStatus status, List<Object> args) {
        StringBuilder sql = new StringBuilder();
        if (type != null) {
            sql.append(" AND type = ?");
            args.add(type.name());
        }
        if (status != null) {
            sql.append(" AND status = ?");
            args.add(status.name());
        }
        return sql.toString();
    }

    private List<Map<String, Object>> rows(String sql, Object... args) {
        return jdbc.query(sql, (rs, rowNum) -> row(rs), args);
    }

    private static Map<String, Object> row(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int column = 1; column <= meta.getColumnCount(); column++) {
            Object value = rs.getObject(column);
            if (value instanceof Timestamp stamp) {
                value = stamp.toInstant();
            } else if (value instanceof java.sql.Date date) {
                value = date.toLocalDate();
            }
            row.put(meta.getColumnLabel(column), value);
        }
        return row;
    }

    private static PrivacyRequest mapRequest(ResultSet rs, int rowNum) throws SQLException {
        return new PrivacyRequest(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                PrivacyRequestType.valueOf(rs.getString("type")),
                PrivacyRequestStatus.valueOf(rs.getString("status")),
                instant(rs, "requested_at"),
                instant(rs, "completed_at"),
                instant(rs, "cancelled_at"),
                instant(rs, "grace_ends_at"),
                rs.getString("deferral_reason"),
                instant(rs, "deferred_until"),
                rs.getString("archive_path"),
                instant(rs, "archive_expires_at"),
                instant(rs, "updated_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static String text(UUID value) {
        return value == null ? null : value.toString();
    }
}
