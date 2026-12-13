package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.marketplace.support.DockerSupport;
import com.marketplace.support.RepositoryPaths;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-198: live compose stack smoke test")
class ComposeStackSmokeTest {

    private static final Duration START_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration HEALTH_TIMEOUT = Duration.ofMinutes(4);

    @Test
    @DisplayName("AC-198: compose starts five services and the proxy serves health")
    void composeStack_servesHealthThroughProxy() throws Exception {
        Assumptions.assumeTrue(DockerSupport.isAvailable(), "Docker daemon is not available");

        Path compose = RepositoryPaths.resolve("infra/docker-compose.yml");
        Path repositoryRoot = compose.getParent().getParent();
        String project = "feat001-" + UUID.randomUUID().toString().substring(0, 8);
        int frontendPort = freePort();
        int prometheusPort = freePort();
        int grafanaPort = freePort();
        Map<String, String> environment = Map.of(
                "FRONTEND_PORT", Integer.toString(frontendPort),
                "PROMETHEUS_PORT", Integer.toString(prometheusPort),
                "GRAFANA_PORT", Integer.toString(grafanaPort));
        Path upLog = Files.createTempFile("compose-up-", ".log");

        try {
            DockerSupport.Result up = DockerSupport.run(repositoryRoot, environment, START_TIMEOUT, upLog,
                    "docker", "compose", "-p", project, "-f", compose.toString(), "up", "-d");
            assertThat(up.exitCode()).as("compose up output:%n%s", up.output()).isZero();

            awaitHealthy(frontendPort);

            DockerSupport.Result services = DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(1),
                    Files.createTempFile("compose-ps-", ".log"),
                    "docker", "compose", "-p", project, "-f", compose.toString(), "ps", "--services",
                    "--filter", "status=running");
            assertThat(services.exitCode()).as("compose ps output:%n%s", services.output()).isZero();
            assertThat(services.output()).contains("postgres", "backend", "frontend", "prometheus", "grafana");
        } finally {
            DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(5),
                    Files.createTempFile("compose-down-", ".log"),
                    "docker", "compose", "-p", project, "-f", compose.toString(), "down", "-v",
                    "--remove-orphans", "--rmi", "local");
        }
    }

    private static void awaitHealthy(int frontendPort) throws InterruptedException {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        URI uri = URI.create("http://localhost:" + frontendPort + "/api/v1/health");
        long deadline = System.nanoTime() + HEALTH_TIMEOUT.toNanos();
        String last = "no response";
        while (System.nanoTime() < deadline) {
            try {
                HttpResponse<String> response = client.send(
                        HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                last = response.statusCode() + " " + response.body();
                if (response.statusCode() == 200 && response.body().contains("\"status\":\"UP\"")) {
                    return;
                }
            } catch (IOException ex) {
                last = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            }
            Thread.sleep(1000);
        }
        fail("Health endpoint did not become UP through the proxy; last response: " + last);
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
