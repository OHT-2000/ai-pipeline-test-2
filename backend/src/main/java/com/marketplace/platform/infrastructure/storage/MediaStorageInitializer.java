package com.marketplace.platform.infrastructure.storage;

import com.marketplace.platform.domain.MediaStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Warns at startup when the local media root is unusable (ADR-005).
 *
 * <p>Uploads are not part of FEAT-001, so an unusable root never blocks startup; FEAT-005 turns
 * the warning into request failures.
 */
@Component
public class MediaStorageInitializer implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(MediaStorageInitializer.class);

    private final MediaStorage mediaStorage;

    public MediaStorageInitializer(MediaStorage mediaStorage) {
        this.mediaStorage = mediaStorage;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!mediaStorage.isAvailable()) {
            LOG.warn("Local media storage is not available; media uploads will fail until it is configured");
        }
    }
}
