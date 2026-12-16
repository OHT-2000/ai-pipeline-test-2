package com.marketplace.trading.application;

import java.util.UUID;

/**
 * In-process publication of public auction state to the listing event stream (RULE-713, ADR-011).
 *
 * <p>Delivery is best-effort and never part of the business transaction.
 */
public interface ListingEvents {

    /**
     * Publishes one event to every subscriber of a listing.
     *
     * @param listingId listing id
     * @param name event name
     * @param payload public payload without bidder identity
     */
    void publish(UUID listingId, String name, Object payload);

    /**
     * Subscribes to the events of one listing.
     *
     * @param listingId listing id
     * @param listener subscriber
     * @return registration to close when the connection ends
     */
    Registration subscribe(UUID listingId, Listener listener);

    /**
     * One published event with its per-listing monotonic id.
     *
     * @param listingId listing id
     * @param eventId per-listing event id
     * @param name event name
     * @param payload public payload
     */
    record PublishedEvent(UUID listingId, long eventId, String name, Object payload) {
    }

    /**
     * Subscriber callback.
     */
    interface Listener {

        void onEvent(PublishedEvent event);

        void onClosed(UUID listingId);
    }

    /**
     * Subscription handle.
     */
    interface Registration extends AutoCloseable {

        @Override
        void close();
    }
}
