package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.RepositoryPaths;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-198: local compose stack definition")
class ComposeStackContractTest {

    @Test
    @DisplayName("AC-198: compose starts PostgreSQL, backend, frontend proxy, Prometheus and Grafana")
    void composeDeclaresAllFiveServices() throws Exception {
        String compose = Files.readString(RepositoryPaths.resolve("infra/docker-compose.yml"));

        assertThat(compose).contains("  postgres:");
        assertThat(compose).contains("  backend:");
        assertThat(compose).contains("  frontend:");
        assertThat(compose).contains("  prometheus:");
        assertThat(compose).contains("  grafana:");
        assertThat(compose).contains("postgres:16-alpine");
        assertThat(compose).contains("media-data:/data/media");
    }

    @Test
    @DisplayName("AC-198: the proxy forwards /api to the backend health endpoint")
    void proxyForwardsApiTraffic() throws Exception {
        String nginx = Files.readString(RepositoryPaths.resolve("infra/nginx.conf"));

        assertThat(nginx).contains("location /api/");
        assertThat(nginx).contains("proxy_pass http://backend:8080");
    }

    @Test
    @DisplayName("AC-198 / ADR-013: Prometheus scrapes every 15s and retains 15 days")
    void prometheusConfigurationMatchesDecision() throws Exception {
        String prometheus = Files.readString(RepositoryPaths.resolve("infra/prometheus/prometheus.yml"));
        String compose = Files.readString(RepositoryPaths.resolve("infra/docker-compose.yml"));

        assertThat(prometheus).contains("scrape_interval: 15s");
        assertThat(prometheus).contains("backend:8080");
        assertThat(prometheus).contains("/actuator/prometheus");
        assertThat(compose).contains("--storage.tsdb.retention.time=15d");
        assertThat(RepositoryPaths.resolve("infra/grafana/dashboards/marketplace-overview.json")).exists();
    }
}
