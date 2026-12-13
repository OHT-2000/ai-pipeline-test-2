package com.marketplace.platform.infrastructure.storage;

import com.marketplace.platform.domain.MediaStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Local filesystem media adapter confined to the configured root (ADR-005).
 */
@Component
public class LocalMediaStorage implements MediaStorage {

    private final Path root;

    public LocalMediaStorage(MediaStorageProperties properties) {
        this.root = properties.root().toAbsolutePath().normalize();
    }

    @Override
    public boolean isAvailable() {
        return Files.isDirectory(root) && Files.isWritable(root);
    }

    @Override
    public Path store(String relativePath, byte[] content) {
        Objects.requireNonNull(content, "content");
        Path target = resolveInsideRoot(relativePath);
        Path directory = target.getParent();
        if (directory == null) {
            throw new IllegalArgumentException("media path must name a file");
        }
        try {
            Files.createDirectories(directory);
            Path temporary = Files.createTempFile(directory, ".upload-", ".tmp");
            Files.write(temporary, content);
            moveAtomically(temporary, target);
            return target;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to store media file", ex);
        }
    }

    @Override
    public Optional<Path> resolve(String relativePath) {
        Path candidate = resolveInsideRoot(relativePath);
        return Files.exists(candidate) ? Optional.of(candidate) : Optional.empty();
    }

    private Path resolveInsideRoot(String relativePath) {
        Objects.requireNonNull(relativePath, "relativePath");
        Path relative = Path.of(relativePath);
        if (relative.isAbsolute()) {
            throw new IllegalArgumentException("media path must be relative");
        }
        Path candidate = root.resolve(relative).normalize();
        if (!candidate.startsWith(root) || candidate.equals(root)) {
            throw new IllegalArgumentException("media path escapes the media root");
        }
        return candidate;
    }

    private void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
