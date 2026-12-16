package com.marketplace.communication.domain;

import java.util.UUID;

/**
 * Minimal listing projection needed to open an inquiry.
 *
 * @param id listing id
 * @param sellerId listing owner
 * @param status listing lifecycle status
 * @param title listing title
 */
public record ListingInquiryInfo(UUID id, UUID sellerId, String status, String title) {
}
