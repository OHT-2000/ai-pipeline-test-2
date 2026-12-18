package com.marketplace.privacy.infrastructure;

import com.marketplace.platform.domain.MediaStorage;
import com.marketplace.privacy.domain.MediaRemoval;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Removes stored media objects inside the local media root (FR-1306, AC-227).
 */
@Component
public class LocalMediaRemoval implements MediaRemoval {

    private static final Logger LOG = LoggerFactory.getLogger(LocalMediaRemoval.class);

    private final MediaStorage storage;

    public LocalMediaRemoval(MediaStorage storage) {
        this.storage = storage;
    }

    @Override
    public boolean remove(String relativePath) {
        try {
            Optional<Path> path = storage.resolve(relativePath);
            if (path.isEmpty()) {
                return true;
            }
            Files.deleteIfExists(path.orElseThrow());
            return Files.notExists(path.orElseThrow());
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Could not remove a stored media object", ex);
            return false;
        }
    }
}
