package com.marketplace.insight.application;

import com.marketplace.insight.domain.AdminMetrics;
import com.marketplace.insight.domain.InsightRepository;
import com.marketplace.insight.domain.MetricPoint;
import com.marketplace.insight.domain.MetricSeries;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads aggregated business metrics for an inclusive UTC date range (FR-1204, FR-1207, AC-132).
 */
@Service
public class QueryMetrics {

    static final int MAX_RANGE_DAYS = 366;

    private final InsightRepository repository;

    public QueryMetrics(InsightRepository repository) {
        this.repository = repository;
    }

    /**
     * Builds the admin metrics response.
     *
     * @param rawFrom inclusive start day, {@code YYYY-MM-DD}
     * @param rawTo inclusive end day, {@code YYYY-MM-DD}
     * @return metrics or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<AdminMetrics> execute(String rawFrom, String rawTo) {
        LocalDate from;
        LocalDate to;
        try {
            from = LocalDate.parse(rawFrom == null ? "" : rawFrom.trim());
        } catch (DateTimeParseException ex) {
            return invalid("from", "Use a date in YYYY-MM-DD format");
        }
        try {
            to = LocalDate.parse(rawTo == null ? "" : rawTo.trim());
        } catch (DateTimeParseException ex) {
            return invalid("to", "Use a date in YYYY-MM-DD format");
        }
        if (from.isAfter(to)) {
            return invalid("to", "The start date must not be after the end date");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            return invalid("to", "Choose a range of at most " + MAX_RANGE_DAYS + " days");
        }

        Map<String, Map<LocalDate, Long>> stored = new LinkedHashMap<>();
        for (InsightRepository.MetricRow row : repository.findDailyMetrics(from, to)) {
            stored.computeIfAbsent(row.name(), key -> new TreeMap<>()).merge(row.date(), row.value(),
                    Long::sum);
        }

        List<MetricSeries> series = new ArrayList<>();
        for (MetricName metric : MetricName.values()) {
            if (metric.stored()) {
                series.add(new MetricSeries(metric.metricName(), points(stored.get(metric.metricName()))));
            }
        }
        series.add(new MetricSeries(MetricName.RATING_AVERAGE_MILLI.metricName(),
                averagePoints(stored.get(MetricName.RATINGS_TOTAL.metricName()),
                        stored.get(MetricName.RATING_SCORE_TOTAL.metricName()))));
        series.add(new MetricSeries(MetricName.SCHEDULED_JOB_FAILURES_TOTAL.metricName(),
                points(group(repository.findJobFailures(from, to)))));
        series.sort(Comparator.comparingInt(item -> MetricName.fromName(item.name()).ordinal()));
        return Result.ok(new AdminMetrics(from, to, series));
    }

    private static Map<LocalDate, Long> group(List<InsightRepository.MetricRow> rows) {
        Map<LocalDate, Long> grouped = new TreeMap<>();
        for (InsightRepository.MetricRow row : rows) {
            grouped.merge(row.date(), row.value(), Long::sum);
        }
        return grouped;
    }

    private static List<MetricPoint> points(Map<LocalDate, Long> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.entrySet().stream()
                .map(entry -> new MetricPoint(entry.getKey(), entry.getValue()))
                .toList();
    }

    private static List<MetricPoint> averagePoints(Map<LocalDate, Long> counts, Map<LocalDate, Long> scores) {
        if (counts == null || counts.isEmpty()) {
            return List.of();
        }
        List<MetricPoint> points = new ArrayList<>();
        counts.forEach((date, count) -> {
            if (count > 0) {
                long score = scores == null ? 0L : scores.getOrDefault(date, 0L);
                points.add(new MetricPoint(date, Math.round(score * 1000.0 / count)));
            }
        });
        return List.copyOf(points);
    }

    private static Result<AdminMetrics> invalid(String field, String message) {
        return Result.err(new DomainError(ErrorCode.MARKETPLACE_INVALID_FILTER,
                "The metrics date range is invalid", List.of(new FieldViolation(field, message))));
    }
}
