package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-200: startup fails with a non-zero exit outside the local profile")
class RequiredSecretsStartupTest {

    @Test
    @DisplayName("AC-200: a non-local startup without JWT_SECRET exits non-zero")
    void startupWithoutSecrets_exitsNonZero() throws Exception {
        ProcessBuilder builder = new ProcessBuilder(
                javaExecutable(),
                "-cp",
                testClasspath(),
                "com.marketplace.MarketplaceApplication",
                "--spring.profiles.active=ci",
                "--server.port=0");
        builder.environment().remove("JWT_SECRET");
        builder.environment().remove("DB_PASSWORD");
        builder.environment().remove("SPRING_PROFILES_ACTIVE");
        builder.redirectErrorStream(true);

        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(120, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
        }

        assertThat(finished).as("process finished").isTrue();
        assertThat(process.exitValue()).as("exit code").isNotZero();
        assertThat(output).contains("Missing required configuration");
    }

    private static String javaExecutable() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private static String testClasspath() throws IOException {
        String classpath = System.getProperty("surefire.test.class.path");
        return classpath != null ? classpath : System.getProperty("java.class.path");
    }
}
