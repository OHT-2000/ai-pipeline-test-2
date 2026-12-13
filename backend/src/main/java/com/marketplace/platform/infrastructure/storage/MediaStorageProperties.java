package com.marketplace.platform.infrastructure.storage;

import java.nio.file.Path;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Local media storage configuration (ADR-005).
 *
 * @param root absolute or relative media root, {@code MEDIA_ROOT} with default {@code /data/media}
 */
@ConfigurationProperties(prefix = "marketplace.media")
public record MediaStorageProperties(Path root) {

    public MediaStorageProperties {
        Objects.requireNonNull(root, "root");
    }
}
