package com.marketplace.platform.observability;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Records each business event in the database and in Micrometer (ADR-010, ADR-013).
 */
@Primary
@Component
public class CompositeMetricRecorder implements MetricRecorder {

    private final JdbcMetricRecorder database;
    private final MicrometerMetricRecorder micrometer;

    public CompositeMetricRecorder(JdbcMetricRecorder database, MicrometerMetricRecorder micrometer) {
        this.database = database;
        this.micrometer = micrometer;
    }

    @Override
    public void add(MetricName metric, long delta) {
        micrometer.add(metric, delta);
        database.add(metric, delta);
    }
}
