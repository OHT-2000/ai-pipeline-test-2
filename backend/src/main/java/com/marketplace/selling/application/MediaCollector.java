package com.marketplace.selling.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.selling.domain.MediaUploadRow;
import java.time.Duration;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Removes unattached or deleted media after the retention window (FR-512, AC-212).
 */
@Component
public class MediaCollector {

    private static final int BATCH_SIZE = 100;

    private final ListingRepository repository;
    private final MediaService mediaService;
    private final ClockPort clock;

    public MediaCollector(ListingRepository repository, MediaService mediaService, ClockPort clock) {
        this.repository = repository;
        this.mediaService = mediaService;
        this.clock = clock;
    }

    /**
     * Runs one collection pass.
     *
     * @return number of removed media rows
     */
    @Scheduled(fixedDelayString = "${marketplace.media.gc-interval-ms:3600000}",
            initialDelayString = "${marketplace.media.gc-initial-delay-ms:60000}")
    @Transactional
    public int collect() {
        List<MediaUploadRow> orphans = repository.findOrphanMedia(
                clock.now().minus(Duration.ofHours(24)), BATCH_SIZE);
        int removed = 0;
        for (MediaUploadRow media : orphans) {
            mediaService.deleteStored(media.storagePath());
            repository.deleteMedia(media.id());
            removed++;
        }
        return removed;
    }
}
