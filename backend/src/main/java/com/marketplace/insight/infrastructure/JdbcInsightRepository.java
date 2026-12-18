package com.marketplace.insight.infrastructure;

import com.marketplace.insight.domain.AuditEntryView;
import com.marketplace.insight.domain.InsightRepository;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for aggregated metrics and read-only audit queries (DB-021, DB-024, DB-027).
 */
@Repository
public class JdbcInsightRepository implements InsightRepository {

    private static final RowMapper<MetricRow> METRIC_MAPPER = (rs, row) -> new MetricRow(
            rs.getString("metric_name"), rs.getDate("stat_date").toLocalDate(), rs.getLong("value"));

    private static final RowMapper<AuditEntryView> AUDIT_MAPPER = (rs, row) -> new AuditEntryView(
            rs.getLong("id"),
            instant(rs, "created_at"),
            rs.getObject("actor_id", UUID.class),
            rs.getString("actor_roles"),
            rs.getString("action"),
            rs.getString("target_type"),
            rs.getObject("target_id", UUID.class),
            rs.getString("reason_code"),
            rs.getString("correlation_id"));

    private final JdbcTemplate jdbc;

    public JdbcInsightRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<MetricRow> findDailyMetrics(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT metric_name, stat_date, value
                FROM metric_daily
                WHERE stat_date BETWEEN ? AND ?
                ORDER BY stat_date, metric_name
                """, METRIC_MAPPER, Date.valueOf(from), Date.valueOf(to));
    }

    @Override
    public List<MetricRow> findJobFailures(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT 'scheduled_job_failures_total' AS metric_name,
                       (started_at AT TIME ZONE 'UTC')::date AS stat_date,
                       count(*) AS value
                FROM scheduled_job_run
                WHERE status = 'FAILED'
                  AND (started_at AT TIME ZONE 'UTC')::date BETWEEN ? AND ?
                GROUP BY (started_at AT TIME ZONE 'UTC')::date
                ORDER BY stat_date
                """, METRIC_MAPPER, Date.valueOf(from), Date.valueOf(to));
    }

    @Override
    public List<AuditEntryView> findAudit(AuditFilter filter, int page, int size) {
        List<Object> args = new ArrayList<>();
        String where = where(filter, args);
        args.add(size);
        args.add((long) page * size);
        String sql = """
                SELECT id, created_at, actor_id, actor_roles, action, target_type, target_id, reason_code,
                       correlation_id
                FROM audit_log
                """ + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";
        return jdbc.query(sql, AUDIT_MAPPER, args.toArray());
    }

    @Override
    public long countAudit(AuditFilter filter) {
        List<Object> args = new ArrayList<>();
        String where = where(filter, args);
        Long count = jdbc.queryForObject("SELECT count(*) FROM audit_log " + where, Long.class,
                args.toArray());
        return count == null ? 0 : count;
    }

    private static String where(AuditFilter filter, List<Object> args) {
        StringBuilder sql = new StringBuilder(" WHERE 1 = 1");
        if (filter.targetType() != null) {
            sql.append(" AND target_type = ?");
            args.add(filter.targetType());
        }
        if (filter.targetId() != null) {
            sql.append(" AND target_id = ?");
            args.add(filter.targetId());
        }
        if (filter.actorId() != null) {
            sql.append(" AND actor_id = ?");
            args.add(filter.actorId());
        }
        return sql.toString();
    }

    private static java.time.Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
