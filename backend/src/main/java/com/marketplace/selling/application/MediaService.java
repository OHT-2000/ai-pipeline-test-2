package com.marketplace.selling.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.MediaStorage;
import com.marketplace.platform.domain.Result;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.selling.domain.MediaUploadRow;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Upload, serve and delete local listing media (FR-504, FR-511, RULE-510..512).
 */
@Service
public class MediaService {

    private static final long MAX_BYTES = 5L * 1024L * 1024L;
    private static final List<String> PURPOSES = List.of("LISTING", "BANNER");

    private final ListingRepository repository;
    private final MediaStorage storage;
    private final ImageInspector inspector;
    private final UploadRateLimiter rateLimiter;
    private final ClockPort clock;

    public MediaService(ListingRepository repository, MediaStorage storage, ImageInspector inspector,
            UploadRateLimiter rateLimiter, ClockPort clock) {
        this.repository = repository;
        this.storage = storage;
        this.inspector = inspector;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Validates and stores an upload (FR-504).
     *
     * @param actor authenticated seller
     * @param file multipart file
     * @param purpose LISTING or BANNER
     * @return ready media metadata or a business error
     */
    @Transactional
    public Result<SellingViews.MediaUploadView> upload(CurrentUser actor, MultipartFile file, String purpose) {
        if (!isSeller(actor)) {
            return Result.err(ErrorCode.MARKETPLACE_FORBIDDEN, "Seller capability is required");
        }
        if (purpose == null || !PURPOSES.contains(purpose)) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "purpose must be LISTING or BANNER");
        }
        Result<Boolean> allowed = rateLimiter.allow(actor.id());
        if (!allowed.isOk()) {
            return Result.err(allowed.failure().orElseThrow());
        }
        if (file == null || file.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_UNSUPPORTED_IMAGE, "An image file is required");
        }
        if (file.getSize() > MAX_BYTES) {
            return Result.err(ErrorCode.MARKETPLACE_IMAGE_TOO_LARGE, "Upload exceeds 5 MiB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            return Result.err(ErrorCode.MARKETPLACE_INTERNAL_ERROR, "Could not read the upload");
        }
        if (bytes.length > MAX_BYTES) {
            return Result.err(ErrorCode.MARKETPLACE_IMAGE_TOO_LARGE, "Upload exceeds 5 MiB");
        }
        Result<ImageInspector.ImageInfo> inspected = inspector.inspect(file.getContentType(), bytes);
        if (!inspected.isOk()) {
            return Result.err(inspected.failure().orElseThrow());
        }
        if (!storage.isAvailable()) {
            return Result.err(ErrorCode.MARKETPLACE_MEDIA_STORAGE_UNAVAILABLE,
                    "Local media storage is unavailable");
        }
        ImageInspector.ImageInfo info = inspected.successValue().orElseThrow();
        UUID mediaId = UUID.randomUUID();
        String relativePath = "u/" + actor.id() + "/" + mediaId + info.extension();
        try {
            storage.store(relativePath, bytes);
            repository.insertMedia(mediaId, actor.id(), relativePath, purpose, info.contentType(),
                    bytes.length, info.width(), info.height(), clock.now());
        } catch (RuntimeException ex) {
            deleteStored(relativePath);
            return Result.err(ErrorCode.MARKETPLACE_MEDIA_STORAGE_UNAVAILABLE,
                    "Could not store the upload");
        }
        return Result.ok(new SellingViews.MediaUploadView(mediaId, "READY", relativePath, info.width(),
                info.height(), info.contentType(), bytes.length, contentUrl(mediaId)));
    }

    /**
     * Serves media bytes to the owner or, once attached, to the public (FR-504).
     *
     * @param actor optional authenticated caller
     * @param mediaId media id
     * @return bytes and content type or a business error
     */
    public Result<SellingViews.MediaContent> content(CurrentUser actor, UUID mediaId) {
        Optional<MediaUploadRow> found = repository.findMedia(mediaId);
        if (found.isEmpty() || "DELETED".equals(found.orElseThrow().status())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Media not found");
        }
        MediaUploadRow media = found.orElseThrow();
        boolean attached = repository.isMediaAttached(mediaId);
        if (!attached) {
            if (actor == null) {
                return Result.err(ErrorCode.MARKETPLACE_UNAUTHENTICATED, "Access token is missing or invalid");
            }
            if (!actor.id().equals(media.ownerId())) {
                return Result.err(ErrorCode.MARKETPLACE_FORBIDDEN, "Media belongs to another user");
            }
        }
        Optional<Path> path = storage.resolve(media.storagePath());
        if (path.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Media file not found");
        }
        try {
            return Result.ok(new SellingViews.MediaContent(Files.readAllBytes(path.orElseThrow()),
                    media.contentType(), attached));
        } catch (IOException ex) {
            return Result.err(ErrorCode.MARKETPLACE_INTERNAL_ERROR, "Could not read media");
        }
    }

    /**
     * Deletes an unattached upload (FR-504).
     *
     * @param actor owner
     * @param mediaId media id
     * @return success or a business error
     */
    @Transactional
    public Result<Boolean> delete(CurrentUser actor, UUID mediaId) {
        if (!isSeller(actor)) {
            return Result.err(ErrorCode.MARKETPLACE_FORBIDDEN, "Seller capability is required");
        }
        Optional<MediaUploadRow> found = repository.findMedia(mediaId);
        if (found.isEmpty() || !actor.id().equals(found.orElseThrow().ownerId())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Media not found");
        }
        if (repository.isMediaAttached(mediaId)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Attached media must be removed from its listing first");
        }
        deleteStored(found.orElseThrow().storagePath());
        repository.deleteMedia(mediaId);
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Deletes a stored object if present.
     *
     * @param relativePath server-generated relative path
     */
    public void deleteStored(String relativePath) {
        try {
            Optional<Path> path = storage.resolve(relativePath);
            if (path.isPresent()) {
                Files.deleteIfExists(path.orElseThrow());
            }
        } catch (IOException | RuntimeException ignored) {
            // Storage cleanup is best-effort; the database row remains authoritative.
        }
    }

    /**
     * Builds the public content URL for a media id.
     *
     * @param mediaId media id
     * @return relative content URL
     */
    public static String contentUrl(UUID mediaId) {
        return "/api/v1/media/" + mediaId + "/content";
    }

    private static boolean isSeller(CurrentUser actor) {
        return actor != null && actor.roles().contains("SELLER");
    }
}
