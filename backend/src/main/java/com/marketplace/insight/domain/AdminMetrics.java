package com.marketplace.insight.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * Admin metrics response for one date range (FR-1204, AC-132).
 *
 * @param from first UTC day
 * @param to last UTC day
 * @param metrics registered series, empty points when the range has no data
 */
public record AdminMetrics(LocalDate from, LocalDate to, List<MetricSeries> metrics) {
    public AdminMetrics {
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
    }
}
