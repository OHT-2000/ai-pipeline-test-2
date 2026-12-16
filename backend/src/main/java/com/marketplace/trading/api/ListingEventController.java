package com.marketplace.trading.api;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trading.application.AuctionQueryService;
import com.marketplace.trading.application.BidViews;
import com.marketplace.trading.application.ListingEvents;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

/**
 * Anonymous server-sent event stream of public auction state (FR-713, RULE-713, ADR-011).
 *
 * <p>Sends the current public state on connect, then {@code bid} and {@code closed} events. The payload
 * never contains bidder identity beyond the masked display name.
 */
@RestController
@RequestMapping("/api/v1/catalog/listings")
public class ListingEventController {

    private static final Logger log = LoggerFactory.getLogger(ListingEventController.class);

    private static final long STREAM_TIMEOUT_MILLIS = Duration.ofMinutes(30).toMillis();
    private static final Duration HEARTBEAT = Duration.ofSeconds(20);
    private static final Duration CLOSE_GRACE = Duration.ofSeconds(2);
    private static final int MAX_CONNECTIONS_PER_ADDRESS = 8;

    private final AuctionQueryService queries;
    private final ListingEvents events;
    private final ProblemDetailsFactory problems;
    private final ObjectMapper objectMapper;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "listing-events");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, AtomicInteger> connections = new ConcurrentHashMap<>();

    public ListingEventController(AuctionQueryService queries, ListingEvents events,
            ProblemDetailsFactory problems, ObjectMapper objectMapper) {
        this.queries = queries;
        this.events = events;
        this.problems = problems;
        this.objectMapper = objectMapper;
    }

    /**
     * Streams public auction state for one listing.
     *
     * @param id listing id
     * @param request current request
     * @param response current response, used only for problem documents
     * @return the event stream
     */
    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable UUID id, HttpServletRequest request, HttpServletResponse response) {
        Result<BidViews.AuctionStateView> state = queries.state(id);
        if (!state.isOk()) {
            writeProblem(request, response, state.failure().orElseThrow());
            return null;
        }
        String address = request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
        AtomicInteger open = connections.computeIfAbsent(address, ignored -> new AtomicInteger());
        if (open.incrementAndGet() > MAX_CONNECTIONS_PER_ADDRESS) {
            releaseConnection(address);
            writeProblem(request, response, DomainError.of(ErrorCode.MARKETPLACE_RATE_LIMITED,
                    "Too many event streams", Map.of("retryAfterSeconds", 30)));
            return null;
        }
        // Proxies must not buffer the stream (ADR-011): nginx honours X-Accel-Buffering.
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return openStream(id, state.successValue().orElseThrow(), address);
    }

    private void releaseConnection(String address) {
        connections.computeIfPresent(address, (key, value) -> value.decrementAndGet() <= 0 ? null : value);
    }

    private SseEmitter openStream(UUID listingId, BidViews.AuctionStateView state, String address) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        Object sendLock = new Object();
        AtomicBoolean finished = new AtomicBoolean();
        AtomicReference<ListingEvents.Registration> registration = new AtomicReference<>();
        AtomicReference<ScheduledFuture<?>> heartbeat = new AtomicReference<>();

        Runnable cleanup = () -> {
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            ListingEvents.Registration current = registration.get();
            if (current != null) {
                current.close();
            }
            ScheduledFuture<?> beat = heartbeat.get();
            if (beat != null) {
                beat.cancel(false);
            }
            releaseConnection(address);
        };

        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(error -> cleanup.run());

        heartbeat.set(scheduler.scheduleAtFixedRate(() -> {
            synchronized (sendLock) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException ex) {
                    cleanup.run();
                }
            }
        }, HEARTBEAT.toSeconds(), HEARTBEAT.toSeconds(), TimeUnit.SECONDS));

        registration.set(events.subscribe(listingId, new ListingEvents.Listener() {
            @Override
            public void onEvent(ListingEvents.PublishedEvent event) {
                synchronized (sendLock) {
                    try {
                        emitter.send(SseEmitter.event().id(Long.toString(event.eventId()))
                                .name(event.name()).data(json(event.payload())));
                    } catch (IOException | IllegalStateException ex) {
                        cleanup.run();
                        return;
                    }
                }
                if ("closed".equals(event.name())) {
                    scheduler.schedule(() -> {
                        try {
                            emitter.complete();
                        } catch (IllegalStateException ex) {
                            log.debug("Stream for {} was already completed", listingId);
                        }
                        cleanup.run();
                    }, CLOSE_GRACE.toSeconds(), TimeUnit.SECONDS);
                }
            }

            @Override
            public void onClosed(UUID closedListingId) {
                cleanup.run();
            }
        }));

        synchronized (sendLock) {
            try {
                emitter.send(SseEmitter.event().name("state").data(json(state)));
            } catch (IOException ex) {
                cleanup.run();
            }
        }
        return emitter;
    }

    private String json(Object payload) {
        return objectMapper.writeValueAsString(payload);
    }

    private void writeProblem(HttpServletRequest request, HttpServletResponse response, DomainError error) {
        try {
            ResponseEntity<ProblemDetail> entity = problems.response(error, request);
            response.setStatus(error.status());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            entity.getHeaders().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
            objectMapper.writeValue(response.getOutputStream(), entity.getBody());
        } catch (IOException ex) {
            log.debug("Could not write the event stream problem document", ex);
        }
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }
}
