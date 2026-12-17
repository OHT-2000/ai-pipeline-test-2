package com.marketplace.marketing.infrastructure;

import com.marketplace.marketing.domain.Banner;
import com.marketplace.marketing.domain.BannerRepository;
import com.marketplace.marketing.domain.BannerSlot;
import com.marketplace.marketing.domain.DailyStatistic;
import com.marketplace.marketing.domain.ServingBanner;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for banners and aggregate daily statistics (DB-022, DB-023).
 */
@Repository
public class JdbcBannerRepository implements BannerRepository {

    private static final String COLUMNS = """
            b.id, b.title, b.media_id, b.alt_text, b.target_url, b.slot, b.active, b.priority,
            b.max_clicks, b.starts_at, b.ends_at, b.created_by, b.created_at, b.updated_at,
            b.deleted_at, b.version
            """;

    private static final String SERVING_COLUMNS = COLUMNS + """
            , m.storage_path,
            COALESCE((SELECT sum(s.clicks) FROM banner_daily_stat s WHERE s.banner_id = b.id), 0)
                AS total_clicks
            """;

    private static final String SERVING_FROM = """
            FROM banner b
            JOIN media_upload m ON m.id = b.media_id
            """;

    private static final String SERVING_WHERE = """
            WHERE b.slot = ? AND b.active = true AND b.deleted_at IS NULL
              AND b.starts_at <= ? AND ? < b.ends_at
              AND (b.max_clicks IS NULL
                   OR COALESCE((SELECT sum(s.clicks) FROM banner_daily_stat s WHERE s.banner_id = b.id), 0)
                      < b.max_clicks)
            """;

    private final JdbcTemplate jdbc;

    public JdbcBannerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UUID insert(String title, UUID mediaId, String altText, String targetUrl, String slot,
            boolean active, int priority, Integer maxClicks, Instant startsAt, Instant endsAt, UUID createdBy,
            Instant now) {
        return jdbc.queryForObject("""
                INSERT INTO banner (title, media_id, alt_text, target_url, slot, active, priority, max_clicks,
                                    starts_at, ends_at, created_by, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, title, mediaId, altText, targetUrl, slot, active, priority, maxClicks,
                ts(startsAt), ts(endsAt), createdBy, ts(now), ts(now));
    }

    @Override
    public Optional<Banner> findById(UUID id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM banner b WHERE b.id = ?", this::mapBanner, id)
                .stream().findFirst();
    }

    @Override
    public int update(UUID id, String title, UUID mediaId, String altText, String targetUrl, String slot,
            boolean active, int priority, Integer maxClicks, Instant startsAt, Instant endsAt,
            int expectedVersion, Instant now) {
        return jdbc.update("""
                UPDATE banner SET title = ?, media_id = ?, alt_text = ?, target_url = ?, slot = ?, active = ?,
                    priority = ?, max_clicks = ?, starts_at = ?, ends_at = ?, version = version + 1,
                    updated_at = ?
                WHERE id = ? AND version = ? AND deleted_at IS NULL
                """, title, mediaId, altText, targetUrl, slot, active, priority, maxClicks, ts(startsAt),
                ts(endsAt), ts(now), id, expectedVersion);
    }

    @Override
    public int softDelete(UUID id, Instant now) {
        return jdbc.update("""
                UPDATE banner SET active = false, deleted_at = ?, updated_at = ?, version = version + 1
                WHERE id = ? AND deleted_at IS NULL
                """, ts(now), ts(now), id);
    }

    @Override
    public List<ServingBanner> findServingCandidates(BannerSlot slot, Instant now) {
        return jdbc.query("SELECT " + SERVING_COLUMNS + SERVING_FROM + SERVING_WHERE
                        + " ORDER BY b.priority ASC, b.created_at DESC, b.id DESC",
                this::mapServing, slot.name(), ts(now), ts(now));
    }

    @Override
    public Optional<ServingBanner> findServingById(UUID id, Instant now) {
        String where = """
                WHERE b.active = true AND b.deleted_at IS NULL
                  AND b.starts_at <= ? AND ? < b.ends_at
                  AND (b.max_clicks IS NULL
                       OR COALESCE((SELECT sum(s.clicks) FROM banner_daily_stat s WHERE s.banner_id = b.id), 0)
                          < b.max_clicks)
                  AND b.id = ?
                """;
        return jdbc.query("SELECT " + SERVING_COLUMNS + SERVING_FROM + where,
                this::mapServing, ts(now), ts(now), id).stream().findFirst();
    }

    @Override
    public List<Banner> findAdmin(Boolean active, int page, int size) {
        if (active == null) {
            return jdbc.query("SELECT " + COLUMNS + " FROM banner b ORDER BY b.created_at DESC, b.id DESC"
                            + " LIMIT ? OFFSET ?",
                    this::mapBanner, size, (long) page * size);
        }
        return jdbc.query("SELECT " + COLUMNS + " FROM banner b WHERE b.active = ?"
                        + " ORDER BY b.created_at DESC, b.id DESC LIMIT ? OFFSET ?",
                this::mapBanner, active, size, (long) page * size);
    }

    @Override
    public long countAdmin(Boolean active) {
        Long count = active == null
                ? jdbc.queryForObject("SELECT count(*) FROM banner", Long.class)
                : jdbc.queryForObject("SELECT count(*) FROM banner WHERE active = ?", Long.class, active);
        return count == null ? 0 : count;
    }

    @Override
    public void incrementImpression(UUID id, LocalDate date) {
        jdbc.update("""
                INSERT INTO banner_daily_stat (banner_id, stat_date, impressions, clicks)
                VALUES (?, ?, 1, 0)
                ON CONFLICT (banner_id, stat_date)
                DO UPDATE SET impressions = banner_daily_stat.impressions + 1
                """, id, Date.valueOf(date));
    }

    @Override
    public void incrementClick(UUID id, LocalDate date) {
        jdbc.update("""
                INSERT INTO banner_daily_stat (banner_id, stat_date, impressions, clicks)
                VALUES (?, ?, 0, 1)
                ON CONFLICT (banner_id, stat_date)
                DO UPDATE SET clicks = banner_daily_stat.clicks + 1
                """, id, Date.valueOf(date));
    }

    @Override
    public List<DailyStatistic> findStatistics(UUID id, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT stat_date, impressions, clicks FROM banner_daily_stat
                WHERE banner_id = ? AND stat_date BETWEEN ? AND ?
                ORDER BY stat_date
                """, (rs, row) -> new DailyStatistic(rs.getDate("stat_date").toLocalDate(),
                rs.getLong("impressions"), rs.getLong("clicks")), id, Date.valueOf(from), Date.valueOf(to));
    }

    @Override
    public Optional<MediaInfo> findMedia(UUID mediaId) {
        return jdbc.query("""
                SELECT id, storage_path, purpose, status FROM media_upload WHERE id = ?
                """, (rs, row) -> new MediaInfo(rs.getObject("id", UUID.class), rs.getString("storage_path"),
                rs.getString("purpose"), rs.getString("status")), mediaId).stream().findFirst();
    }

    private Banner mapBanner(ResultSet rs, int row) throws SQLException {
        return new Banner(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getObject("media_id", UUID.class), rs.getString("alt_text"), rs.getString("target_url"),
                BannerSlot.valueOf(rs.getString("slot")), rs.getBoolean("active"), rs.getInt("priority"),
                rs.getObject("max_clicks", Integer.class), instant(rs, "starts_at"), instant(rs, "ends_at"),
                rs.getObject("created_by", UUID.class), instant(rs, "created_at"), instant(rs, "updated_at"),
                instant(rs, "deleted_at"), rs.getInt("version"));
    }

    private ServingBanner mapServing(ResultSet rs, int row) throws SQLException {
        return new ServingBanner(mapBanner(rs, row), rs.getString("storage_path"), rs.getLong("total_clicks"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp ts(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
