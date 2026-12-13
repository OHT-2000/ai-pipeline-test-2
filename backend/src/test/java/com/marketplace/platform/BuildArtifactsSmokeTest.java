package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.DockerSupport;
import com.marketplace.support.RepositoryPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-201: executable jar and container image build")
class BuildArtifactsSmokeTest {

    @Test
    @DisplayName("AC-201: the backend builds one executable jar and a runnable image with /app/app.jar")
    void buildsExecutableJarAndImage() throws Exception {
        Assumptions.assumeTrue(DockerSupport.isAvailable(), "Docker daemon is not available");

        Path repositoryRoot = RepositoryPaths.resolve("backend/pom.xml").getParent().getParent();
        assertExecutableJarWhenPresent(repositoryRoot);

        String tag = "feat001-build-" + UUID.randomUUID().toString().substring(0, 8);
        try {
            DockerSupport.Result build = DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(15),
                    Files.createTempFile("docker-build-", ".log"),
                    "docker", "build", "-f", "backend/Dockerfile", "-t", tag, ".");
            assertThat(build.exitCode()).as("docker build output:%n%s", build.output()).isZero();

            DockerSupport.Result inspect = DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(1),
                    Files.createTempFile("docker-inspect-", ".log"), "docker", "image", "inspect", tag);
            assertThat(inspect.exitCode()).as("docker image inspect output:%n%s", inspect.output()).isZero();

            DockerSupport.Result jar = DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(2),
                    Files.createTempFile("docker-jar-", ".log"),
                    "docker", "run", "--rm", "--entrypoint", "sh", tag, "-c", "test -f /app/app.jar");
            assertThat(jar.exitCode()).as("image jar check output:%n%s", jar.output()).isZero();
        } finally {
            DockerSupport.run(repositoryRoot, Map.of(), Duration.ofMinutes(2),
                    Files.createTempFile("docker-rmi-", ".log"), "docker", "rmi", "-f", tag);
        }
    }

    private static void assertExecutableJarWhenPresent(Path repositoryRoot) throws Exception {
        Path target = repositoryRoot.resolve("backend/target");
        if (!Files.isDirectory(target)) {
            return;
        }
        List<Path> jars;
        try (Stream<Path> files = Files.list(target)) {
            jars = files.filter(path -> {
                String name = path.getFileName().toString();
                return name.startsWith("marketplace-backend-") && name.endsWith(".jar");
            }).toList();
        }
        if (jars.isEmpty()) {
            return;
        }
        assertThat(jars).hasSize(1);
        try (JarFile jar = new JarFile(jars.get(0).toFile())) {
            assertThat(jar.getManifest().getMainAttributes().getValue("Main-Class"))
                    .isEqualTo("org.springframework.boot.loader.launch.JarLauncher");
            assertThat(jar.getManifest().getMainAttributes().getValue("Start-Class"))
                    .isEqualTo("com.marketplace.MarketplaceApplication");
        }
    }
}
