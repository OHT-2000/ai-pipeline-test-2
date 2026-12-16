package com.marketplace.communication.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for inquiry threads and messages (DB-017, DB-018).
 */
public interface InquiryRepository {

    Optional<ListingInquiryInfo> findListing(UUID listingId);

    Optional<Inquiry> findThread(UUID threadId);

    Optional<Inquiry> findThread(UUID listingId, UUID buyerId);

    List<Inquiry> listThreads(UUID userId, boolean seller, int size, int offset);

    long countThreads(UUID userId, boolean seller);

    Optional<UUID> insertThread(UUID listingId, UUID buyerId, UUID sellerId, Instant now);

    List<Message> findMessages(UUID threadId);

    void insertMessage(UUID id, UUID threadId, UUID senderId, String body, Instant createdAt);

    boolean touchThread(UUID threadId, Instant now);

    boolean closeThread(UUID threadId, Instant now);
}
