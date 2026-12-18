package com.marketplace.platform.observability;

import java.util.Arrays;
import java.util.Optional;

/**
 * Closed set of telemetry metric names (FR-1203, FR-1207, AC-138).
 *
 * <p>Stored metrics are incremented in {@code metric_daily}; derived metrics are computed by the
 * admin metrics query and are never written by a domain event.
 */
public enum MetricName {

    REGISTRATIONS_TOTAL("registrations_total", true, true),
    LISTINGS_PUBLISHED_TOTAL("listings_published_total", true, true),
    BIDS_ACCEPTED_TOTAL("bids_accepted_total", true, true),
    ORDERS_PAID_TOTAL("orders_paid_total", true, true),
    BANNER_IMPRESSIONS_TOTAL("banner_impressions_total", true, true),
    BANNER_CLICKS_TOTAL("banner_clicks_total", true, true),
    COMMENTS_TOTAL("comments_total", true, true),
    RATINGS_TOTAL("ratings_total", true, true),
    RATING_SCORE_TOTAL("rating_score_total", true, true),
    RATING_AVERAGE_MILLI("rating_average_milli", false, false),
    SCHEDULED_JOB_FAILURES_TOTAL("scheduled_job_failures_total", false, true);

    private final String metricName;
    private final boolean stored;
    private final boolean recordable;

    MetricName(String metricName, boolean stored, boolean recordable) {
        this.metricName = metricName;
        this.stored = stored;
        this.recordable = recordable;
    }

    public String metricName() {
        return metricName;
    }

    public boolean stored() {
        return stored;
    }

    public boolean recordable() {
        return recordable;
    }

    /**
     * Micrometer counter name; Prometheus appends the {@code _total} suffix.
     *
     * @return base counter name without the Prometheus suffix
     */
    public String micrometerName() {
        String suffix = "_total";
        String base = metricName.endsWith(suffix)
                ? metricName.substring(0, metricName.length() - suffix.length())
                : metricName;
        return "marketplace." + base;
    }

    public static Optional<MetricName> find(String candidate) {
        return Arrays.stream(values()).filter(name -> name.metricName.equals(candidate)).findFirst();
    }

    /**
     * Resolves a registered metric name or rejects an unknown one.
     *
     * @param candidate metric name
     * @return the registered metric
     * @throws IllegalArgumentException when the name is not part of the closed set
     */
    public static MetricName fromName(String candidate) {
        return find(candidate).orElseThrow(() -> new IllegalArgumentException(
                "Unregistered metric name: " + candidate));
    }

    public static boolean isRegistered(String candidate) {
        return find(candidate).isPresent();
    }
}
