package com.marketplace.platform.observability;

import com.marketplace.platform.domain.ClockPort;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stores daily business counters in {@code metric_daily} (DB-024, RULE-1202).
 *
 * <p>The upsert joins the caller's transaction through a savepoint, so a metric write failure only
 * rolls back the metric statement while the business transaction stays usable, and a later business
 * rollback also discards the metric increment. Recording failures are logged without payloads and
 * never surface to the caller.
 */
@Component
public class JdbcMetricRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcMetricRecorder.class);

    private final JdbcTemplate jdbc;
    private final ClockPort clock;
    private final TransactionTemplate nestedTransaction;

    public JdbcMetricRecorder(JdbcTemplate jdbc, ClockPort clock,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.nestedTransaction = new TransactionTemplate(transactionManager);
        this.nestedTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    public void add(MetricName metric, long delta) {
        if (!metric.stored() || delta <= 0) {
            return;
        }
        LocalDate today = LocalDate.ofInstant(clock.now(), ZoneOffset.UTC);
        try {
            nestedTransaction.executeWithoutResult(status -> jdbc.update("""
                    INSERT INTO metric_daily (metric_name, stat_date, value, updated_at)
                    VALUES (?, ?, ?, now())
                    ON CONFLICT (metric_name, stat_date)
                    DO UPDATE SET value = metric_daily.value + EXCLUDED.value, updated_at = now()
                    """, metric.metricName(), Date.valueOf(today), delta));
        } catch (RuntimeException ex) {
            LOG.warn("Business metric recording failed for {}", metric.metricName());
        }
    }
}
