package com.marketplace.selling.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.selling.domain.MediaUploadRow;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional orphan-media collection pass behind the media GC scheduler (FR-512, AC-212).
 */
@Service
public class MediaGcRunner {

    private static final int BATCH_SIZE = 100;

    private final ListingRepository repository;
    private final MediaService mediaService;
    private final ClockPort clock;

    public MediaGcRunner(ListingRepository repository, MediaService mediaService, ClockPort clock) {
        this.repository = repository;
        this.mediaService = mediaService;
        this.clock = clock;
    }

    /**
     * Removes one batch of orphaned media rows and their stored objects.
     *
     * @return number of removed media rows
     */
    @Transactional
    public int collectOrphans() {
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
