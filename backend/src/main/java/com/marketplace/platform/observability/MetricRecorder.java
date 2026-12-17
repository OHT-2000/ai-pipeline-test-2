package com.marketplace.platform.observability;

/**
 * Records business telemetry without personal data (FR-1203, RULE-1201, ADR-010).
 */
public interface MetricRecorder {

    /**
     * Adds one to a registered counter for the current UTC day.
     *
     * @param metric registered metric
     */
    default void increment(MetricName metric) {
        add(metric, 1L);
    }

    /**
     * Adds a positive delta to a registered counter for the current UTC day.
     *
     * @param metric registered metric
     * @param delta non-negative amount
     */
    void add(MetricName metric, long delta);
}
