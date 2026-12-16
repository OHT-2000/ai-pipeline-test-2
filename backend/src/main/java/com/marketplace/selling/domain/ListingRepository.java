package com.marketplace.selling.domain;

import com.marketplace.platform.domain.Money;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for listing authoring, media and publication.
 */
public interface ListingRepository {

    Optional<CategoryRef> findCategory(UUID id);

    List<CategoryRef> findActiveCategories();

    UUID insertListing(UUID sellerId, UUID categoryId, String title, String description, String condition,
            String saleMode, Money price, Instant now);

    Optional<ListingRow> findListing(UUID id);

    Optional<ListingRow> findListingForUpdate(UUID id);

    int updateListing(UUID id, UUID categoryId, String title, String description, String condition,
            String saleMode, Money price, int version, Instant now);

    int updateListingStatus(UUID id, String status, int version, Instant now, Instant publishedAt,
            Instant archivedAt);

    void deleteListing(UUID id);

    List<ListingRow> findSellerListings(ListingQuery query);

    long countSellerListings(ListingQuery query);

    Optional<AuctionRow> findAuction(UUID listingId);

    /**
     * Locks the auction row of a listing so every writer follows the auction-then-listing lock order
     * (FEAT-007.md §6, RULE-709).
     *
     * @param listingId listing id
     * @return the locked auction row, empty when the listing has no auction
     */
    Optional<AuctionRow> findAuctionForUpdate(UUID listingId);

    void insertAuction(UUID listingId, Money startPrice, Money reservePrice, Money buyNowPrice,
            Money minimumIncrement, Instant startsAt, Instant endsAt, String status, Instant now);

    void updateAuction(UUID listingId, Money startPrice, Money reservePrice, Money buyNowPrice,
            Money minimumIncrement, Instant startsAt, Instant endsAt, String status, Instant now);

    void deleteAuction(UUID listingId);

    void setAuctionOpen(UUID listingId, Instant startsAt, Instant endsAt, Instant now);

    void cancelAuction(UUID listingId, Instant now);

    List<ListingImageRow> findImages(UUID listingId);

    Optional<ListingImageRow> findImage(UUID listingId, UUID imageId);

    Optional<ListingImageRow> findImageByMedia(UUID listingId, UUID mediaId);

    void setPrimary(UUID listingId, UUID imageId);

    void insertImageWithId(UUID id, UUID listingId, MediaUploadRow media, int position, boolean primary,
            Instant now);

    int countImages(UUID listingId);

    void insertImage(UUID listingId, MediaUploadRow media, int position, boolean primary, Instant now);

    void clearPrimary(UUID listingId);

    void deleteImages(UUID listingId);

    void deleteImage(UUID listingId, UUID imageId);

    void insertRevision(UUID listingId, int revisionNo, UUID changedBy, String summary, String snapshot,
            Instant now);

    int nextRevisionNo(UUID listingId);

    Optional<MediaUploadRow> findMedia(UUID mediaId);

    void insertMedia(UUID mediaId, UUID ownerId, String storagePath, String purpose, String contentType,
            long byteSize, int width, int height, Instant now);

    void updateMediaStatus(UUID mediaId, String status);

    void deleteMedia(UUID mediaId);

    boolean isMediaAttached(UUID mediaId);

    List<MediaUploadRow> findOrphanMedia(Instant readyBefore, int limit);

    boolean hasActiveOrder(UUID listingId);

    boolean hasAnyOrder(UUID listingId);
}
