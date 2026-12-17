package com.marketplace.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-012")
@DisplayName("FEAT-012: metric names form a closed set (AC-138)")
class MetricNameTest {

    @Test
    @DisplayName("every metric exposed by the API is registered and unknown names are rejected")
    void closedSetRejectsUnknownNames() {
        Set<String> names = Arrays.stream(MetricName.values())
                .map(MetricName::metricName)
                .collect(Collectors.toSet());
        assertThat(names).containsExactlyInAnyOrder(
                "registrations_total",
                "listings_published_total",
                "bids_accepted_total",
                "orders_paid_total",
                "banner_impressions_total",
                "banner_clicks_total",
                "comments_total",
                "ratings_total",
                "rating_score_total",
                "rating_average_milli",
                "scheduled_job_failures_total");

        assertThat(MetricName.fromName("comments_total")).isEqualTo(MetricName.COMMENTS_TOTAL);
        assertThat(MetricName.isRegistered("user_email")).isFalse();
        assertThatThrownBy(() -> MetricName.fromName("user_email"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unregistered metric name");
    }

    @Test
    @DisplayName("derived metrics are not persisted and rating average is never incremented")
    void derivedMetricsAreNotStored() {
        assertThat(MetricName.RATING_AVERAGE_MILLI.stored()).isFalse();
        assertThat(MetricName.RATING_AVERAGE_MILLI.recordable()).isFalse();
        assertThat(MetricName.SCHEDULED_JOB_FAILURES_TOTAL.stored()).isFalse();
        assertThat(MetricName.SCHEDULED_JOB_FAILURES_TOTAL.recordable()).isTrue();
        assertThat(MetricName.COMMENTS_TOTAL.stored()).isTrue();
        assertThat(MetricName.COMMENTS_TOTAL.micrometerName()).isEqualTo("marketplace.comments");
    }

    @Test
    @DisplayName("micrometerName strips only an actual _total suffix")
    void micrometerNameStripsOnlyTotalSuffix() {
        for (MetricName metric : MetricName.values()) {
            String name = metric.metricName();
            String expected = name.endsWith("_total")
                    ? "marketplace." + name.substring(0, name.length() - "_total".length())
                    : "marketplace." + name;
            assertThat(metric.micrometerName()).as(name).isEqualTo(expected);
        }
        assertThat(MetricName.RATING_AVERAGE_MILLI.micrometerName())
                .isEqualTo("marketplace.rating_average_milli");
        assertThat(MetricName.SCHEDULED_JOB_FAILURES_TOTAL.micrometerName())
                .isEqualTo("marketplace.scheduled_job_failures");
    }
}
