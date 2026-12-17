package com.marketplace.platform.observability;

import com.marketplace.platform.domain.ClockPort;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores daily business counters in {@code metric_daily} (DB-024, RULE-1202).
 *
 * <p>The upsert joins the caller's transaction so an idempotent replay that does not create a new
 * business event cannot increment the counter. Recording failures are logged without payloads and
 * never surface to the caller.
 */
@Component
public class JdbcMetricRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcMetricRecorder.class);

    private final JdbcTemplate jdbc;
    private final ClockPort clock;

    public JdbcMetricRecorder(JdbcTemplate jdbc, ClockPort clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void add(MetricName metric, long delta) {
        if (!metric.stored() || delta <= 0) {
            return;
        }
        LocalDate today = LocalDate.ofInstant(clock.now(), ZoneOffset.UTC);
        try {
            jdbc.update("""
                    INSERT INTO metric_daily (metric_name, stat_date, value, updated_at)
                    VALUES (?, ?, ?, now())
                    ON CONFLICT (metric_name, stat_date)
                    DO UPDATE SET value = metric_daily.value + EXCLUDED.value, updated_at = now()
                    """, metric.metricName(), Date.valueOf(today), delta);
        } catch (RuntimeException ex) {
            LOG.warn("Business metric recording failed for {}", metric.metricName());
        }
    }
}
