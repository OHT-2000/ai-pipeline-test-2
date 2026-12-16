package com.marketplace.trading.infrastructure;

import com.marketplace.trading.application.ListingEvents;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * In-process subscriber registry for the listing event stream (ADR-011).
 *
 * <p>Event ids are monotonic per listing. The single-instance local POC keeps subscribers in memory.
 */
@Component
public class InProcessListingEvents implements ListingEvents {

    private static final Logger log = LoggerFactory.getLogger(InProcessListingEvents.class);

    private final Map<UUID, Channel> channels = new ConcurrentHashMap<>();

    @Override
    public void publish(UUID listingId, String name, Object payload) {
        Channel channel = channels.get(listingId);
        if (channel == null) {
            return;
        }
        PublishedEvent event = new PublishedEvent(listingId, channel.nextId(), name, payload);
        for (Listener listener : channel.listeners) {
            try {
                listener.onEvent(event);
            } catch (RuntimeException ex) {
                log.debug("Dropping auction event subscriber for {}", listingId, ex);
            }
        }
        if ("closed".equals(name)) {
            for (Listener listener : List.copyOf(channel.listeners)) {
                try {
                    listener.onClosed(listingId);
                } catch (RuntimeException ex) {
                    log.debug("Dropping auction close subscriber for {}", listingId, ex);
                }
            }
            channel.listeners.clear();
        }
    }

    @Override
    public Registration subscribe(UUID listingId, Listener listener) {
        Channel channel = channels.computeIfAbsent(listingId, ignored -> new Channel());
        channel.listeners.add(listener);
        return () -> {
            channel.listeners.remove(listener);
            if (channel.listeners.isEmpty()) {
                channels.remove(listingId, channel);
            }
        };
    }

    private static final class Channel {

        private final AtomicLong sequence = new AtomicLong();
        private final List<Listener> listeners = new CopyOnWriteArrayList<>();

        private long nextId() {
            return sequence.incrementAndGet();
        }
    }
}
