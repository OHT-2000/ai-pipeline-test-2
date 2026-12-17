package com.marketplace.platform.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Exposes recordable business counters to Prometheus for the Grafana overview (NFR-008, ADR-013).
 */
@Component
public class MicrometerMetricRecorder {

    private final MeterRegistry registry;

    public MicrometerMetricRecorder(MeterRegistry registry) {
        this.registry = registry;
    }

    public void add(MetricName metric, long delta) {
        if (!metric.recordable() || delta <= 0) {
            return;
        }
        Counter counter = Counter.builder(metric.micrometerName())
                .description("Marketplace business counter " + metric.metricName())
                .register(registry);
        counter.increment(delta);
    }
}
