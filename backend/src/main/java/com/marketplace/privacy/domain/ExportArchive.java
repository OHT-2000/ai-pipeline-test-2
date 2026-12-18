package com.marketplace.privacy.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Writes export archives to the local media volume (ADR-005, FR-1303).
 */
public interface ExportArchive {

    /**
     * Stores one archive and returns its server-generated relative key.
     *
     * @param userId subject account id
     * @param requestId export request id
     * @param content ZIP bytes
     * @return relative storage key
     */
    String store(UUID userId, UUID requestId, byte[] content);

    /**
     * Loads a stored archive.
     *
     * @param relativePath server-generated key
     * @return archive bytes when present
     */
    Optional<byte[]> load(String relativePath);
}
