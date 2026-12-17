package com.marketplace.insight.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * One daily aggregate point for the admin metrics response (FR-1204).
 *
 * @param date UTC day
 * @param value integer aggregate
 */
public record MetricPoint(LocalDate date, long value) {
    public MetricPoint {
        if (date == null) {
            throw new IllegalArgumentException("date is required");
        }
    }

    public static List<MetricPoint> copyOf(List<MetricPoint> points) {
        return points == null ? List.of() : List.copyOf(points);
    }
}
