package com.marketplace.selling.domain;

import java.util.UUID;

/**
 * Persisted listing image (DB-009).
 *
 * @param id image id
 * @param mediaId media upload id
 * @param objectKey server-generated relative storage path
 * @param contentType validated content type
 * @param byteSize validated size
 * @param width pixel width
 * @param height pixel height
 * @param position zero-based order
 * @param primary whether this image is the primary image
 */
public record ListingImageRow(UUID id, UUID mediaId, String objectKey, String contentType, long byteSize,
        int width, int height, int position, boolean primary) {
}
