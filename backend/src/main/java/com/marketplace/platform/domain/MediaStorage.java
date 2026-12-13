package com.marketplace.platform.domain;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Local media storage port (ADR-005, NFR-017).
 *
 * <p>Paths are server-generated and relative to the configured media root; absolute paths and
 * traversal segments are rejected.
 */
public interface MediaStorage {

    /**
     * Reports whether the media root is present and writable.
     *
     * @return {@code true} when uploads can be stored
     */
    boolean isAvailable();

    /**
     * Stores content under a relative path confined to the media root.
     *
     * @param relativePath server-generated relative path
     * @param content validated file bytes
     * @return the absolute path of the stored file
     */
    Path store(String relativePath, byte[] content);

    /**
     * Resolves a relative path inside the media root.
     *
     * @param relativePath server-generated relative path
     * @return the absolute path when it exists inside the root
     */
    Optional<Path> resolve(String relativePath);
}
