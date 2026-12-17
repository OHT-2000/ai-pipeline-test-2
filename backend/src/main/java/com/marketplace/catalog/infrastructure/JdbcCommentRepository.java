package com.marketplace.catalog.infrastructure;

import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.catalog.domain.ListingComment;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for public listing comments (DB-029).
 */
@Repository
public class JdbcCommentRepository implements CommentRepository {

    private static final String COLUMNS = """
            c.id, c.listing_id, c.author_id, u.display_name AS author_display_name, c.body,
            c.created_at, c.edited_at, c.version, c.deleted_at, c.deleted_by
            """;

    private static final String FROM = """
            FROM listing_comment c JOIN app_user u ON u.id = c.author_id
            """;

    private final JdbcTemplate jdbc;

    public JdbcCommentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<String> findListingStatus(UUID listingId) {
        return jdbc.query("SELECT status FROM listing WHERE id = ?",
                (rs, row) -> rs.getString("status"), listingId).stream().findFirst();
    }

    @Override
    public List<ListingComment> findVisible(UUID listingId, int size, long offset) {
        return jdbc.query("SELECT " + COLUMNS + FROM
                + " WHERE c.listing_id = ? AND c.deleted_at IS NULL"
                + " ORDER BY c.created_at DESC, c.id DESC LIMIT ? OFFSET ?",
                this::map, listingId, size, offset);
    }

    @Override
    public long countVisible(UUID listingId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM listing_comment WHERE listing_id = ? AND deleted_at IS NULL
                """, Long.class, listingId);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<ListingComment> findComment(UUID commentId) {
        return jdbc.query("SELECT " + COLUMNS + FROM + " WHERE c.id = ?", this::map, commentId)
                .stream().findFirst();
    }

    @Override
    public void insert(ListingComment comment) {
        jdbc.update("""
                INSERT INTO listing_comment (id, listing_id, author_id, body, created_at, edited_at,
                    version, deleted_at, deleted_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, comment.id(), comment.listingId(), comment.authorId(), comment.body(),
                timestamp(comment.createdAt()), timestamp(comment.editedAt()), comment.version(),
                timestamp(comment.deletedAt()), comment.deletedBy());
    }

    @Override
    public boolean updateBody(UUID commentId, int expectedVersion, String body, Instant now) {
        return jdbc.update("""
                UPDATE listing_comment SET body = ?, edited_at = ?, version = version + 1
                WHERE id = ? AND version = ? AND deleted_at IS NULL
                """, body, timestamp(now), commentId, expectedVersion) == 1;
    }

    @Override
    public boolean softDelete(UUID commentId, UUID deletedBy, Instant now) {
        return jdbc.update("""
                UPDATE listing_comment SET deleted_at = ?, deleted_by = ?
                WHERE id = ? AND deleted_at IS NULL
                """, timestamp(now), deletedBy, commentId) == 1;
    }

    private ListingComment map(ResultSet rs, int row) throws SQLException {
        return new ListingComment(rs.getObject("id", UUID.class),
                rs.getObject("listing_id", UUID.class), rs.getObject("author_id", UUID.class),
                rs.getString("author_display_name"), rs.getString("body"), instant(rs, "created_at"),
                instant(rs, "edited_at"), rs.getInt("version"), instant(rs, "deleted_at"),
                rs.getObject("deleted_by", UUID.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
