package com.marketplace.communication.application;

import com.marketplace.communication.domain.Inquiry;
import com.marketplace.communication.domain.Message;
import java.util.List;
import java.util.UUID;

/**
 * Builds participant-safe projections for inquiry responses.
 */
final class InquiryViewAssembler {

    private InquiryViewAssembler() {
    }

    static InquiryViews.InquiryView detail(Inquiry inquiry, List<Message> messages, UUID viewerId) {
        boolean seller = inquiry.isSeller(viewerId);
        return new InquiryViews.InquiryView(inquiry.id(), inquiry.listingId(), inquiry.listingTitle(),
                inquiry.status(), inquiry.lastActivityAt(), inquiry.createdAt(), inquiry.closedAt(),
                seller ? "seller" : "buyer", seller && inquiry.isOpen(), participant(inquiry, false),
                participant(inquiry, true), messages.stream().map(InquiryViewAssembler::message).toList());
    }

    static InquiryViews.InquirySummary summary(Inquiry inquiry, UUID viewerId) {
        boolean seller = inquiry.isSeller(viewerId);
        return new InquiryViews.InquirySummary(inquiry.id(), inquiry.listingId(), inquiry.listingTitle(),
                inquiry.status(), inquiry.lastActivityAt(), inquiry.createdAt(), seller ? "seller" : "buyer",
                seller && inquiry.isOpen(), participant(inquiry, !seller));
    }

    static InquiryViews.MessageView message(Message message) {
        return new InquiryViews.MessageView(message.id(), message.senderId(), message.senderDisplayName(),
                message.body(), message.createdAt());
    }

    private static InquiryViews.ParticipantView participant(Inquiry inquiry, boolean seller) {
        return seller
                ? new InquiryViews.ParticipantView(inquiry.sellerId(), inquiry.sellerDisplayName(),
                        inquiry.sellerCity())
                : new InquiryViews.ParticipantView(inquiry.buyerId(), inquiry.buyerDisplayName(),
                        inquiry.buyerCity());
    }
}
