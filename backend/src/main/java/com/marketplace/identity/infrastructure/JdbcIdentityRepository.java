package com.marketplace.identity.infrastructure;

import com.marketplace.identity.domain.Account;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.identity.domain.Consent;
import com.marketplace.identity.domain.ConsentType;
import com.marketplace.identity.domain.IdentityRepository;
import com.marketplace.identity.domain.RefreshToken;
import com.marketplace.identity.domain.ResetToken;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for identity persistence (DB-001..DB-006).
 */
@Repository
public class JdbcIdentityRepository implements IdentityRepository {

    private static final String ACCOUNT_COLUMNS = """
            id, email::text AS email, password_hash, display_name, phone_e164, city,
            contact_sharing_enabled, contact_sharing_updated_at, session_invalid_before, status, created_at,
            updated_at, version
            """;

    private final JdbcTemplate jdbc;

    public JdbcIdentityRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Account> findAccountByEmail(String email) {
        return jdbc.query("SELECT " + ACCOUNT_COLUMNS + " FROM app_user WHERE email = ?",
                this::mapAccount, email).stream().findFirst();
    }

    @Override
    public Optional<Account> findAccountById(UUID id) {
        return jdbc.query("SELECT " + ACCOUNT_COLUMNS + " FROM app_user WHERE id = ?",
                this::mapAccount, id).stream().findFirst();
    }

    @Override
    public UUID insertAccount(String email, String passwordHash, String displayName, String phone, String city,
            Instant now) {
        return jdbc.queryForObject("""
                INSERT INTO app_user (email, password_hash, display_name, phone_e164, city, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, email, passwordHash, displayName, phone, city, ts(now), ts(now));
    }

    @Override
    public void addRole(UUID userId, String role, Instant now) {
        jdbc.update("""
                INSERT INTO user_role (user_id, role, granted_at) VALUES (?, ?, ?)
                ON CONFLICT (user_id, role) DO NOTHING
                """, userId, role, ts(now));
    }

    @Override
    public List<String> findRoles(UUID userId) {
        return jdbc.queryForList("SELECT role FROM user_role WHERE user_id = ? ORDER BY role",
                String.class, userId);
    }

    @Override
    public void updateLastLogin(UUID userId, Instant now) {
        jdbc.update("UPDATE app_user SET last_login_at = ? WHERE id = ?", ts(now), userId);
    }

    @Override
    public void updatePasswordHash(UUID userId, String passwordHash, Instant now) {
        jdbc.update("""
                UPDATE app_user SET password_hash = ?, updated_at = ?, version = version + 1
                WHERE id = ?
                """, passwordHash, ts(now), userId);
    }

    @Override
    public boolean cancelDeletion(UUID userId, Instant now) {
        return jdbc.update("""
                UPDATE app_user SET status = 'ACTIVE', updated_at = ?, version = version + 1
                WHERE id = ? AND status = 'PENDING_DELETION'
                """, ts(now), userId) == 1;
    }

    @Override
    public boolean hasOpenErasure(UUID userId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM privacy_request
                                WHERE user_id = ? AND type = 'ERASURE'
                                  AND status IN ('REQUESTED', 'DEFERRED'))
                """, Boolean.class, userId);
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean isErasureGraceOpen(UUID userId, Instant now) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM privacy_request
                                WHERE user_id = ? AND type = 'ERASURE'
                                  AND status IN ('REQUESTED', 'DEFERRED')
                                  AND grace_ends_at > ?)
                """, Boolean.class, userId, ts(now));
        return Boolean.TRUE.equals(exists);
    }

    @Override
    public boolean cancelOpenPrivacyRequest(UUID userId, Instant now) {
        return jdbc.update("""
                UPDATE privacy_request
                   SET status = 'CANCELLED', cancelled_at = ?, status_updated_at = ?, updated_at = ?,
                       version = version + 1
                 WHERE user_id = ? AND type = 'ERASURE' AND status IN ('REQUESTED','DEFERRED')
                """, ts(now), ts(now), ts(now), userId) > 0;
    }

    @Override
    public void invalidateSessionsBefore(UUID userId, Instant cutoff) {
        jdbc.update("UPDATE app_user SET session_invalid_before = ? WHERE id = ?", ts(cutoff), userId);
    }

    @Override
    public void updateProfile(UUID userId, String displayName, String phone, String city,
            boolean contactSharingEnabled, Instant contactSharingUpdatedAt, Instant now) {
        jdbc.update("""
                UPDATE app_user
                SET display_name = ?, phone_e164 = ?, city = ?, contact_sharing_enabled = ?,
                    contact_sharing_updated_at = ?, updated_at = ?, version = version + 1
                WHERE id = ?
                """, displayName, phone, city, contactSharingEnabled, ts(contactSharingUpdatedAt), ts(now), userId);
    }

    @Override
    public List<Consent> findConsents(UUID userId) {
        return jdbc.query("""
                SELECT id, user_id, consent_type, document_version, granted_at, revoked_at, source
                FROM consent_record WHERE user_id = ? ORDER BY granted_at DESC
                """, this::mapConsent, userId);
    }

    @Override
    public void insertConsent(UUID userId, ConsentType type, String documentVersion, Instant grantedAt,
            Instant revokedAt, String source) {
        jdbc.update("""
                INSERT INTO consent_record (user_id, consent_type, document_version, granted_at, revoked_at, source)
                VALUES (?, ?, ?, ?, ?, ?)
                """, userId, type.name(), documentVersion, ts(grantedAt), ts(revokedAt), source);
    }

    @Override
    public void revokeLatestConsent(UUID userId, ConsentType type, Instant revokedAt) {
        jdbc.update("""
                UPDATE consent_record SET revoked_at = ?
                WHERE id = (
                    SELECT id FROM consent_record
                    WHERE user_id = ? AND consent_type = ? AND revoked_at IS NULL
                    ORDER BY granted_at DESC LIMIT 1
                )
                """, ts(revokedAt), userId, type.name());
    }

    @Override
    public void insertRefreshToken(UUID id, UUID userId, UUID familyId, byte[] tokenHash, Instant issuedAt,
            Instant expiresAt) {
        jdbc.update("""
                INSERT INTO refresh_token (id, user_id, family_id, token_hash, issued_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, userId, familyId, tokenHash, ts(issuedAt), ts(expiresAt));
    }

    @Override
    public Optional<RefreshToken> findRefreshToken(byte[] tokenHash) {
        return jdbc.query("""
                SELECT id, user_id, family_id, token_hash, issued_at, expires_at, revoked_at, replaced_by_id
                FROM refresh_token WHERE token_hash = ?
                """, this::mapRefreshToken, tokenHash).stream().findFirst();
    }

    @Override
    public void revokeRefreshToken(UUID id, Instant revokedAt) {
        jdbc.update("UPDATE refresh_token SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL",
                ts(revokedAt), id);
    }

    @Override
    public boolean consumeRefreshToken(UUID oldId, UUID newId, Instant revokedAt) {
        return jdbc.update("""
                UPDATE refresh_token SET revoked_at = ?, replaced_by_id = ?
                WHERE id = ? AND revoked_at IS NULL AND replaced_by_id IS NULL
                """, ts(revokedAt), newId, oldId) == 1;
    }

    @Override
    public void deleteRefreshToken(UUID id) {
        jdbc.update("DELETE FROM refresh_token WHERE id = ?", id);
    }

    @Override
    public void revokeFamily(UUID familyId, Instant revokedAt) {
        jdbc.update("UPDATE refresh_token SET revoked_at = ? WHERE family_id = ? AND revoked_at IS NULL",
                ts(revokedAt), familyId);
    }

    @Override
    public void revokeAllRefreshTokens(UUID userId, Instant revokedAt) {
        jdbc.update("UPDATE refresh_token SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL",
                ts(revokedAt), userId);
    }

    @Override
    public void insertResetToken(UUID id, UUID userId, byte[] tokenHash, Instant expiresAt, Instant createdAt) {
        jdbc.update("""
                INSERT INTO password_reset_token (id, user_id, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, ?)
                """, id, userId, tokenHash, ts(expiresAt), ts(createdAt));
    }

    @Override
    public Optional<ResetToken> findResetToken(byte[] tokenHash) {
        return jdbc.query("""
                SELECT id, user_id, token_hash, expires_at, used_at, created_at
                FROM password_reset_token WHERE token_hash = ?
                """, this::mapResetToken, tokenHash).stream().findFirst();
    }

    @Override
    public boolean claimResetToken(UUID tokenId, Instant usedAt) {
        return jdbc.update("""
                UPDATE password_reset_token SET used_at = ?
                WHERE id = ? AND used_at IS NULL
                """, ts(usedAt), tokenId) == 1;
    }

    @Override
    public void consumeResetTokens(UUID userId, Instant usedAt) {
        jdbc.update("""
                UPDATE password_reset_token SET used_at = ?
                WHERE user_id = ? AND used_at IS NULL
                """, ts(usedAt), userId);
    }

    @Override
    public void recordLoginAttempt(UUID userId, String emailHash, String ipHash, boolean success, Instant at) {
        jdbc.update("""
                INSERT INTO login_attempt (user_id, email_hash, ip_hash, success, attempted_at)
                VALUES (?, ?, ?, ?, ?)
                """, userId, emailHash, ipHash, success, ts(at));
    }

    @Override
    public int consecutiveFailures(String emailHash, Instant since) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM login_attempt
                WHERE email_hash = ? AND success = false AND attempted_at >= ?
                  AND attempted_at > COALESCE(
                      (SELECT max(attempted_at) FROM login_attempt WHERE email_hash = ? AND success = true),
                      'epoch'::timestamptz)
                """, Integer.class, emailHash, ts(since), emailHash);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<Instant> lastFailure(String emailHash) {
        return jdbc.query("""
                SELECT max(attempted_at) FROM login_attempt
                WHERE email_hash = ? AND success = false
                """, (rs, row) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), emailHash)
                .stream().filter(value -> value != null).findFirst();
    }

    @Override
    public void insertAudit(UUID actorId, String action, String targetType, UUID targetId, String metadata,
            Instant at) {
        jdbc.update("""
                INSERT INTO audit_log (actor_id, action, target_type, target_id, metadata, created_at)
                VALUES (?, ?, ?, ?, ?::jsonb, ?)
                """, actorId, action, targetType, targetId, metadata, ts(at));
    }

    private Account mapAccount(ResultSet rs, int row) throws SQLException {
        return new Account(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("display_name"),
                rs.getString("phone_e164"),
                rs.getString("city"),
                rs.getBoolean("contact_sharing_enabled"),
                instant(rs, "contact_sharing_updated_at"),
                instant(rs, "session_invalid_before"),
                AccountStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                rs.getInt("version"));
    }

    private Consent mapConsent(ResultSet rs, int row) throws SQLException {
        return new Consent(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                ConsentType.valueOf(rs.getString("consent_type")),
                rs.getString("document_version"),
                instant(rs, "granted_at"),
                instant(rs, "revoked_at"),
                rs.getString("source"));
    }

    private RefreshToken mapRefreshToken(ResultSet rs, int row) throws SQLException {
        return new RefreshToken(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("family_id", UUID.class),
                rs.getBytes("token_hash"),
                instant(rs, "issued_at"),
                instant(rs, "expires_at"),
                instant(rs, "revoked_at"),
                rs.getObject("replaced_by_id", UUID.class));
    }

    private ResetToken mapResetToken(ResultSet rs, int row) throws SQLException {
        return new ResetToken(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getBytes("token_hash"),
                instant(rs, "expires_at"),
                instant(rs, "used_at"),
                instant(rs, "created_at"));
    }

    private static Timestamp ts(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
