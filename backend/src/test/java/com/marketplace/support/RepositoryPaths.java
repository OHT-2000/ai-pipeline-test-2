package com.marketplace.support;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates repository files independently of the Maven working directory.
 */
public final class RepositoryPaths {

    private RepositoryPaths() {
    }

    public static Path resolve(String repositoryRelativePath) {
        Path current = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(repositoryRelativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Repository file not found: " + repositoryRelativePath);
    }
}
