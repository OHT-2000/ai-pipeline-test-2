package com.marketplace.privacy.infrastructure;

import com.marketplace.platform.domain.MediaStorage;
import com.marketplace.privacy.domain.ExportArchive;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Stores export archives under the existing local media volume (ADR-005, FR-1303).
 */
@Component
public class LocalExportArchive implements ExportArchive {

    private final MediaStorage storage;

    public LocalExportArchive(MediaStorage storage) {
        this.storage = storage;
    }

    @Override
    public String store(UUID userId, UUID requestId, byte[] content) {
        String relativePath = "privacy/exports/" + userId + "/" + requestId + ".zip";
        storage.store(relativePath, content);
        return relativePath;
    }

    @Override
    public Optional<byte[]> load(String relativePath) {
        return storage.resolve(relativePath).map(LocalExportArchive::read);
    }

    @Override
    public boolean delete(String relativePath) {
        Optional<Path> path = storage.resolve(relativePath);
        if (path.isEmpty()) {
            return false;
        }
        try {
            return Files.deleteIfExists(path.get());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete the export archive", ex);
        }
    }

    private static byte[] read(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the export archive", ex);
        }
    }
}
