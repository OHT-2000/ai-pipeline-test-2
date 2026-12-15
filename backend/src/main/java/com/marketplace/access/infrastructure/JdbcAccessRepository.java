package com.marketplace.access.infrastructure;

import com.marketplace.access.domain.AccessRepository;
import com.marketplace.access.domain.Category;
import com.marketplace.access.domain.ManagedUser;
import com.marketplace.access.domain.UserQuery;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for access-control administration.
 */
@Repository
public class JdbcAccessRepository implements AccessRepository {

    private static final String USER_COLUMNS = """
            u.id, u.email::text AS email, u.display_name, u.status, u.created_at, u.last_login_at,
            COALESCE(array_agg(r.role ORDER BY r.role) FILTER (WHERE r.role IS NOT NULL), '{}') AS roles
            """;

    private final JdbcTemplate jdbc;

    public JdbcAccessRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ManagedUser> findUser(UUID userId) {
        return jdbc.query("""
                SELECT %s
                FROM app_user u LEFT JOIN user_role r ON r.user_id = u.id
                WHERE u.id = ? AND u.status <> 'DELETED'
                GROUP BY u.id
                """.formatted(USER_COLUMNS), this::mapUser, userId).stream().findFirst();
    }

    @Override
    public List<ManagedUser> findUsers(UserQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);
        args.add(query.size());
        args.add(query.page() * query.size());
        return jdbc.query("""
                SELECT %s
                FROM app_user u LEFT JOIN user_role r ON r.user_id = u.id
                %s
                GROUP BY u.id
                ORDER BY u.created_at DESC, u.id
                LIMIT ? OFFSET ?
                """.formatted(USER_COLUMNS, where), this::mapUser, args.toArray());
    }

    @Override
    public long countUsers(UserQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);
        Long count = jdbc.queryForObject("SELECT count(*) FROM app_user u " + where, Long.class,
                args.toArray());
        return count == null ? 0 : count;
    }

    private String where(UserQuery query, List<Object> args) {
        StringBuilder sql = new StringBuilder("WHERE u.status <> 'DELETED'");
        if (query.query() != null) {
            sql.append(" AND (u.email ILIKE ? OR u.display_name ILIKE ?)");
            String like = "%" + query.query() + "%";
            args.add(like);
            args.add(like);
        }
        if (query.role() != null && !"USER".equals(query.role())) {
            sql.append(" AND EXISTS (SELECT 1 FROM user_role ur WHERE ur.user_id = u.id AND ur.role = ?)");
            args.add(query.role());
        }
        if (query.status() != null) {
            sql.append(" AND u.status = ?");
            args.add(query.status());
        }
        return sql.toString();
    }

    @Override
    public boolean hasRole(UUID userId, String role) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM user_role WHERE user_id = ? AND role = ?",
                Integer.class, userId, role);
        return count != null && count > 0;
    }

    @Override
    public void insertRole(UUID userId, String role, UUID grantedBy, Instant now) {
        jdbc.update("""
                INSERT INTO user_role (user_id, role, granted_by, granted_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, role) DO NOTHING
                """, userId, role, grantedBy, ts(now));
    }

    @Override
    public boolean deleteRole(UUID userId, String role) {
        return jdbc.update("DELETE FROM user_role WHERE user_id = ? AND role = ?", userId, role) == 1;
    }

    @Override
    public List<UUID> lockActiveAdmins() {
        return jdbc.queryForList("""
                SELECT u.id FROM app_user u
                JOIN user_role r ON r.user_id = u.id
                WHERE r.role = 'ADMIN' AND u.status = 'ACTIVE'
                FOR UPDATE OF u
                """, UUID.class);
    }

    @Override
    public void insertAudit(UUID actorId, String actorRoles, String action, String targetType, UUID targetId,
            String metadata, String correlationId, Instant at) {
        jdbc.update("""
                INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, metadata,
                                       correlation_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """, actorId, actorRoles, action, targetType, targetId, metadata, correlationId, ts(at));
    }

    @Override
    public List<Category> findCategories() {
        return jdbc.query("""
                SELECT id, slug::text AS slug, name, sort_order, active
                FROM category ORDER BY sort_order, name, id
                """, this::mapCategory);
    }

    @Override
    public Optional<Category> findCategory(UUID id) {
        return jdbc.query("""
                SELECT id, slug::text AS slug, name, sort_order, active
                FROM category WHERE id = ?
                """, this::mapCategory, id).stream().findFirst();
    }

    @Override
    public UUID insertCategory(String slug, String name, int sortOrder, Instant now) {
        return jdbc.queryForObject("""
                INSERT INTO category (slug, name, sort_order, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, slug, name, sortOrder, ts(now), ts(now));
    }

    @Override
    public void updateCategory(UUID id, String name, int sortOrder, boolean active, Instant now) {
        jdbc.update("""
                UPDATE category SET name = ?, sort_order = ?, active = ?, updated_at = ? WHERE id = ?
                """, name, sortOrder, active, ts(now), id);
    }

    @Override
    public void deleteCategory(UUID id) {
        jdbc.update("DELETE FROM category WHERE id = ?", id);
    }

    @Override
    public boolean categoryHasListings(UUID id) {
        Boolean inUse = jdbc.queryForObject("SELECT category_has_listings(?)", Boolean.class, id);
        return Boolean.TRUE.equals(inUse);
    }

    @Override
    public boolean categorySlugExists(String slug, UUID excludingId) {
        Integer count = excludingId == null
                ? jdbc.queryForObject("SELECT count(*) FROM category WHERE slug = ?", Integer.class, slug)
                : jdbc.queryForObject("SELECT count(*) FROM category WHERE slug = ? AND id <> ?",
                        Integer.class, slug, excludingId);
        return count != null && count > 0;
    }

    private ManagedUser mapUser(ResultSet rs, int row) throws SQLException {
        return new ManagedUser(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("display_name"),
                roles(rs),
                rs.getString("status"),
                instant(rs, "created_at"),
                instant(rs, "last_login_at"));
    }

    private static List<String> roles(ResultSet rs) throws SQLException {
        java.sql.Array array = rs.getArray("roles");
        if (array == null) {
            return List.of();
        }
        Object raw = array.getArray();
        if (raw instanceof String[] values) {
            return List.of(values);
        }
        Object[] values = (Object[]) raw;
        List<String> roles = new ArrayList<>();
        for (Object value : values) {
            roles.add(String.valueOf(value));
        }
        return roles;
    }

    private Category mapCategory(ResultSet rs, int row) throws SQLException {
        return new Category(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getInt("sort_order"), rs.getBoolean("active"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
