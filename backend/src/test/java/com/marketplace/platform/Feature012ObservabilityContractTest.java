package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.RepositoryPaths;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-012")
@DisplayName("FEAT-012: observability configuration contract (AC-134, AC-191)")
class Feature012ObservabilityContractTest {

    @Test
    @DisplayName("public nginx proxy rejects actuator instead of proxying it")
    void publicProxyDoesNotRouteActuator() throws IOException {
        String nginx = Files.readString(RepositoryPaths.resolve("infra/nginx.conf"));
        int actuator = nginx.indexOf("location ^~ /actuator/");
        assertThat(actuator).isGreaterThanOrEqualTo(0);
        int next = nginx.indexOf("location", actuator + 1);
        String block = nginx.substring(actuator, next < 0 ? nginx.length() : next);
        assertThat(block).contains("return 404");
        assertThat(block).doesNotContain("proxy_pass");
    }

    @Test
    @DisplayName("Prometheus keeps raw metrics for 15 days")
    void prometheusRetainsFifteenDays() throws IOException {
        String prometheus = Files.readString(RepositoryPaths.resolve("infra/prometheus/prometheus.yml"));
        assertThat(prometheus).containsPattern("retention[=: ]+15d");
        String compose = Files.readString(RepositoryPaths.resolve("infra/docker-compose.yml"));
        assertThat(compose).contains("--storage.tsdb.retention.time=15d");
    }

    @Test
    @DisplayName("Grafana overview dashboard covers banner, comment, rating and job-failure metrics")
    void grafanaOverviewCoversBusinessMetrics() throws IOException {
        String raw = Files.readString(RepositoryPaths.resolve(
                "infra/grafana/provisioning/dashboards/marketplace-overview.json"));
        JsonNode dashboard = new ObjectMapper().readTree(raw);
        assertThat(dashboard.get("title").asText()).contains("Marketplace overview");
        assertThat(raw).contains(
                "marketplace_banner_impressions_total",
                "marketplace_banner_clicks_total",
                "marketplace_comments_total",
                "marketplace_ratings_total",
                "marketplace_rating_score_total",
                "marketplace_scheduled_job_failures_total");
        assertThat(Files.readString(RepositoryPaths.resolve(
                "infra/grafana/provisioning/dashboards/marketplace.yml")))
                .contains("/etc/grafana/provisioning/dashboards");
        assertThat(Files.readString(RepositoryPaths.resolve(
                "infra/grafana/dashboards/marketplace-overview.json")))
                .contains("marketplace_banner_impressions_total",
                        "marketplace_banner_clicks_total",
                        "marketplace_comments_total",
                        "marketplace_ratings_total",
                        "marketplace_rating_score_total",
                        "marketplace_scheduled_job_failures_total");
    }
}
