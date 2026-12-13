package com.marketplace.platform.infrastructure.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("feature-001")
@DisplayName("ADR-005: local media storage confined to the media root")
class LocalMediaStorageTest {

    @TempDir
    Path mediaRoot;

    @Test
    @DisplayName("ADR-005: files are stored and resolved relative to the media root")
    void storeAndResolve_areConfinedToRoot() throws Exception {
        LocalMediaStorage storage = new LocalMediaStorage(new MediaStorageProperties(mediaRoot));

        Path stored = storage.store("listing/abc/image.png", "bytes".getBytes(StandardCharsets.UTF_8));

        assertThat(stored).isEqualTo(mediaRoot.resolve("listing/abc/image.png"));
        assertThat(Files.readString(stored)).isEqualTo("bytes");
        assertThat(storage.resolve("listing/abc/image.png")).contains(stored);
        assertThat(storage.isAvailable()).isTrue();
    }

    @Test
    @DisplayName("ADR-005: absolute paths are rejected")
    void absolutePath_isRejected() {
        LocalMediaStorage storage = new LocalMediaStorage(new MediaStorageProperties(mediaRoot));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> storage.store("/etc/passwd", new byte[] {1}));
    }

    @Test
    @DisplayName("ADR-005: traversal segments are rejected")
    void traversal_isRejected() {
        LocalMediaStorage storage = new LocalMediaStorage(new MediaStorageProperties(mediaRoot));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> storage.store("../escape.png", new byte[] {1}));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> storage.resolve("listing/../../escape.png"));
    }

    @Test
    @DisplayName("ADR-005: missing files resolve to empty")
    void missingFile_resolvesEmpty() {
        LocalMediaStorage storage = new LocalMediaStorage(new MediaStorageProperties(mediaRoot));

        assertThat(storage.resolve("listing/missing.png")).isEmpty();
    }

    @Test
    @DisplayName("ADR-005: an absent root reports unavailable")
    void absentRoot_isUnavailable() {
        LocalMediaStorage storage = new LocalMediaStorage(new MediaStorageProperties(mediaRoot.resolve("missing")));

        assertThat(storage.isAvailable()).isFalse();
    }
}
