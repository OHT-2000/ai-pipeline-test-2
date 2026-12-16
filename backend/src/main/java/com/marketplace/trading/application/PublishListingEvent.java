package com.marketplace.trading.application;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publishes auction events after the business transaction commits (RULE-713, ADR-006, ADR-011).
 */
@Service
public class PublishListingEvent {

    private static final Logger log = LoggerFactory.getLogger(PublishListingEvent.class);

    private final ListingEvents events;

    public PublishListingEvent(ListingEvents events) {
        this.events = events;
    }

    /**
     * Schedules publication after the current transaction commits, or publishes immediately when there
     * is no active transaction.
     *
     * @param listingId listing id
     * @param name event name
     * @param payload public payload
     */
    public void afterCommit(UUID listingId, String name, Object payload) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish(listingId, name, payload);
                }
            });
            return;
        }
        publish(listingId, name, payload);
    }

    private void publish(UUID listingId, String name, Object payload) {
        try {
            events.publish(listingId, name, payload);
        } catch (RuntimeException ex) {
            log.warn("Could not publish {} event for listing {}", name, listingId, ex);
        }
    }
}
