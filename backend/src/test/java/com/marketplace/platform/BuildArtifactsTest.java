package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.RepositoryPaths;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-201: executable jar and container image definition")
class BuildArtifactsTest {

    @Test
    @DisplayName("AC-201: the backend is packaged as one executable Spring Boot jar")
    void backendPackagesExecutableJar() throws Exception {
        String pom = Files.readString(RepositoryPaths.resolve("backend/pom.xml"));
        String dockerfile = Files.readString(RepositoryPaths.resolve("backend/Dockerfile"));

        assertThat(pom).contains("spring-boot-maven-plugin");
        assertThat(dockerfile).contains("ENTRYPOINT");
        assertThat(dockerfile).contains("app.jar");
        assertThat(dockerfile).contains("mvn -B -q package");
    }

    @Test
    @DisplayName("AC-198: the compose stack builds the backend and frontend images")
    void composeBuildsBothImages() throws Exception {
        String compose = Files.readString(RepositoryPaths.resolve("infra/docker-compose.yml"));

        assertThat(compose).contains("dockerfile: backend/Dockerfile");
        assertThat(compose).contains("dockerfile: frontend/Dockerfile");
        assertThat(RepositoryPaths.resolve("frontend/Dockerfile")).exists();
    }
}
