package com.marketplace.selling.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Staged local media (DB-010).
 *
 * @param id media id
 * @param ownerId uploader id
 * @param storagePath relative path under the media root
 * @param purpose LISTING or BANNER
 * @param contentType validated content type
 * @param byteSize validated size
 * @param width pixel width
 * @param height pixel height
 * @param status PENDING, READY, ATTACHED or DELETED
 * @param createdAt upload instant
 */
public record MediaUploadRow(UUID id, UUID ownerId, String storagePath, String purpose, String contentType,
        long byteSize, int width, int height, String status, Instant createdAt) {
}
