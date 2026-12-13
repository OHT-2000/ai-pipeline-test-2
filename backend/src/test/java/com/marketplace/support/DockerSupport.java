package com.marketplace.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs Docker CLI commands for executable AC-198 and AC-201 evidence.
 */
public final class DockerSupport {

    private DockerSupport() {
    }

    public static boolean isAvailable() {
        Path workdir = Path.of(System.getProperty("user.dir"));
        return run(workdir, Map.of(), Duration.ofSeconds(30), null, "docker", "info").exitCode() == 0;
    }

    public static Result run(Path workdir, Map<String, String> environment, Duration timeout, Path logFile,
            String... command) {
        Path log = logFile;
        try {
            if (log == null) {
                log = Files.createTempFile("docker-command-", ".log");
            }
            ProcessBuilder builder = new ProcessBuilder(command)
                    .directory(workdir.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile());
            builder.environment().putAll(environment);
            Process process = builder.start();
            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(10, TimeUnit.SECONDS);
            }
            String output = Files.exists(log) ? Files.readString(log) : "";
            return new Result(finished ? process.exitValue() : -1, output);
        } catch (IOException ex) {
            throw new IllegalStateException("Docker command failed to start: " + String.join(" ", command), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Docker command interrupted: " + String.join(" ", command), ex);
        }
    }

    /**
     * Captured command result.
     *
     * @param exitCode process exit code, or -1 on timeout
     * @param output captured stdout and stderr
     */
    public record Result(int exitCode, String output) {
    }
}
