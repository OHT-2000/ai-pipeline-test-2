package com.marketplace.communication.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Inquiry response payloads from contracts/api-v1.md §10. No email or phone is ever exposed. */
public final class InquiryViews {

    private InquiryViews() {
    }

    public record ParticipantView(UUID id, String displayName, String city) {
    }

    public record MessageView(UUID id, UUID senderId, String senderDisplayName, String body,
            Instant createdAt) {
    }

    public record InquiryView(UUID id, UUID listingId, String listingTitle, String status,
            Instant lastActivityAt, Instant createdAt, Instant closedAt, String viewerRole,
            boolean canClose, ParticipantView buyer, ParticipantView seller, List<MessageView> messages) {

        public InquiryView {
            messages = List.copyOf(messages);
        }
    }

    public record InquirySummary(UUID id, UUID listingId, String listingTitle, String status,
            Instant lastActivityAt, Instant createdAt, String viewerRole, boolean canClose,
            ParticipantView counterparty) {
    }
}
