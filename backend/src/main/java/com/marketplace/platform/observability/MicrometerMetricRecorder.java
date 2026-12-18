package com.marketplace.platform.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Exposes recordable business counters to Prometheus for the Grafana overview (NFR-008, ADR-013).
 */
@Component
public class MicrometerMetricRecorder {

    private static final Logger LOG = LoggerFactory.getLogger(MicrometerMetricRecorder.class);

    private final MeterRegistry registry;

    public MicrometerMetricRecorder(MeterRegistry registry) {
        this.registry = registry;
    }

    public void add(MetricName metric, long delta) {
        if (!metric.recordable() || delta <= 0) {
            return;
        }
        try {
            Counter counter = Counter.builder(metric.micrometerName())
                    .description("Marketplace business counter " + metric.metricName())
                    .register(registry);
            counter.increment(delta);
        } catch (RuntimeException ex) {
            LOG.warn("Micrometer metric recording failed for {}", metric.metricName());
        }
    }
}
