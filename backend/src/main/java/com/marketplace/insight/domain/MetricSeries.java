package com.marketplace.insight.domain;

import java.util.List;

/**
 * One metric series in the admin metrics response (FR-1204, AC-132).
 *
 * @param name registered metric name
 * @param points daily values, ascending by date
 */
public record MetricSeries(String name, List<MetricPoint> points) {
    public MetricSeries {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
        points = points == null ? List.of() : List.copyOf(points);
    }
}
