package com.marketplace.catalog.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-only persistence port for the public catalog (FEAT-006).
 */
public interface CatalogRepository {

    List<CatalogListing> search(CatalogQuery query);

    long count(CatalogQuery query);

    Optional<CatalogListing> findListing(UUID id);

    List<CatalogImage> findImages(UUID listingId);

    boolean categoryExists(String slug);

    record CatalogImage(UUID id, UUID mediaId, String objectKey, String contentType, int width, int height,
            int position, boolean primary) {
    }
}
