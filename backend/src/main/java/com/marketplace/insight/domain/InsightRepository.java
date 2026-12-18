package com.marketplace.insight.domain;

import java.util.List;

/**
 * Persistence port for aggregated metrics and read-only audit queries (FR-1204, FR-1205).
 */
public interface InsightRepository {

    /**
     * Loads stored daily counters in the inclusive range.
     *
     * @param from first day
     * @param to last day
     * @return rows keyed by registered metric name
     */
    List<MetricRow> findDailyMetrics(java.time.LocalDate from, java.time.LocalDate to);

    /**
     * Counts failed scheduled job runs per UTC day.
     *
     * @param from first day
     * @param to last day
     * @return daily failure counts
     */
    List<MetricRow> findJobFailures(java.time.LocalDate from, java.time.LocalDate to);

    /**
     * Finds one audit page, newest first.
     *
     * @param filter audit filter
     * @param page zero-based page
     * @param size page size
     * @return audit rows
     */
    List<AuditEntryView> findAudit(AuditFilter filter, int page, int size);

    /**
     * Counts audit rows matching the filter.
     *
     * @param filter audit filter
     * @return total matching rows
     */
    long countAudit(AuditFilter filter);

    /**
     * One metric row before grouping.
     *
     * @param name metric name
     * @param date UTC day
     * @param value aggregate value
     */
    record MetricRow(String name, java.time.LocalDate date, long value) {
    }

    /**
     * Normalized audit filters.
     *
     * @param targetType optional target type
     * @param targetId optional target id
     * @param actorId optional actor id
     */
    record AuditFilter(String targetType, java.util.UUID targetId, java.util.UUID actorId) {
    }
}
