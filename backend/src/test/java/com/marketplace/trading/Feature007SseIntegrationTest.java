package com.marketplace.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import com.marketplace.trading.application.CloseDueAuctions;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-007")
@Tag("regression")
@DisplayName("FEAT-007: listing event stream")
@TestPropertySource(properties = {
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.bidding.bids-per-minute=1000"
})
class Feature007SseIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CloseDueAuctions closeDueAuctions;

    private HttpTestClient http;
    private UUID category;

    @BeforeEach
    void setUp() {
        jdbc.execute("""
                TRUNCATE TABLE bid, ledger_entry, payment, order_rating, marketplace_order, auction, listing,
                    scheduled_job_run, idempotency_key CASCADE
                """);
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("TEST-712 / AC-083: state on connect, bid and closed events without bidder identity")
    void streamSendsStateBidAndClosed() throws Exception {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id());

        Stream stream = openStream(listing);
        try {
            JsonNode state = stream.nextEvent("state", Duration.ofSeconds(5));
            assertThat(state.get("listingId").asText()).isEqualTo(listing.toString());
            assertThat(state.get("auctionStatus").asText()).isEqualTo("OPEN");
            assertThat(state.get("bidCount").asInt()).isZero();
            assertThat(state.get("currentHighBid").isNull()).isTrue();
            assertThat(state.get("minimumNextBid").get("amountMinor").asLong()).isEqualTo(1000L);

            long startedAt = System.nanoTime();
            assertThat(bid(bidder.token(), listing, 1500L).status()).isEqualTo(201);
            JsonNode bidEvent = stream.nextEvent("bid", Duration.ofSeconds(2));
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
            assertThat(elapsedMillis).isLessThan(2_000L);
            assertThat(bidEvent.get("listingId").asText()).isEqualTo(listing.toString());
            assertThat(bidEvent.get("currentHighBid").get("amountMinor").asLong()).isEqualTo(1500L);
            assertThat(bidEvent.get("bidCount").asInt()).isEqualTo(1);
            assertThat(bidEvent.get("minimumNextBid").get("amountMinor").asLong()).isEqualTo(1600L);
            assertThat(bidEvent.get("bidderDisplayName").asText()).contains("***");
            String payload = bidEvent.toString();
            assertThat(payload).doesNotContain("@example.test");
            assertThat(payload).doesNotContain(bidder.id().toString());
            assertThat(payload).doesNotContain("Test bidder");

            jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                    listing.toString());
            assertThat(closeDueAuctions.runOnce().claimedCount()).isEqualTo(1);
            JsonNode closed = stream.nextEvent("closed", Duration.ofSeconds(5));
            assertThat(closed.get("auctionStatus").asText()).isEqualTo("CLOSED_SOLD");
            assertThat(closed.get("listingStatus").asText()).isEqualTo("SOLD");
            assertThat(closed.get("finalPrice").get("amountMinor").asLong()).isEqualTo(1500L);
        } finally {
            stream.close();
        }

        Stream reconnected = openStream(listing);
        try {
            JsonNode state = reconnected.nextEvent("state", Duration.ofSeconds(5));
            assertThat(state.get("auctionStatus").asText()).isEqualTo("CLOSED_SOLD");
            assertThat(state.get("listingStatus").asText()).isEqualTo("SOLD");
            assertThat(state.get("currentHighBid").get("amountMinor").asLong()).isEqualTo(1500L);
            // CR-011: a closed auction has no next minimum and derives the reserve from the final price.
            assertThat(state.get("minimumNextBid").isNull()).isTrue();
            assertThat(state.get("reserveMet").asBoolean()).isTrue();
            assertThat(reconnected.nextEvent("bid", Duration.ofMillis(700))).isNull();
        } finally {
            reconnected.close();
        }
    }

    @Test
    @DisplayName("AC-083: the stream of an unknown listing returns 404")
    void unknownListingStreamIsNotFound() {
        Response response = http.get("/api/v1/catalog/listings/" + UUID.randomUUID() + "/events", Map.of());
        assertThat(response.status()).isEqualTo(404);
        assertThat(json(response).get("code").asText()).isEqualTo("MARKETPLACE_NOT_FOUND");
    }

    private Stream openStream(UUID listingId) throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/catalog/listings/" + listingId
                                + "/events"))
                .header("Accept", "text/event-stream")
                .GET()
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).contains("text/event-stream");
        // CR-002: the proxy must not buffer small bid/closed frames (ADR-011).
        assertThat(response.headers().firstValue("X-Accel-Buffering").orElse("")).isEqualTo("no");
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-cache");
        return new Stream(response.body());
    }

    private Response bid(String token, UUID listing, long amountMinor) {
        return http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", Map.of("amountMinor", amountMinor, "currency", "EUR"))),
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Idempotency-Key", UUID.randomUUID().toString()));
    }

    private UUID auction(UUID sellerId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'AUCTION', 'ACTIVE', NULL, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Vintage camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.");
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at,
                    status, bid_count)
                VALUES (?::uuid, 1000, 100, now() - interval '1 hour', now() + interval '1 day', 'OPEN', 0)
                """, id.toString());
        return id;
    }

    private Registered register(String prefix) {
        String email = prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", "Test " + prefix);
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("marketingOptIn", false);
        body.put("termsVersion", "2026-01-01");
        body.put("privacyVersion", "2026-01-01");
        Response response = http.post("/api/v1/auth/register", json(body),
                Map.of("Content-Type", "application/json"));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode json = json(response);
        return new Registered(UUID.fromString(json.get("user").get("id").asText()),
                json.get("accessToken").asText());
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode json(Response response) {
        return objectMapper.readTree(response.body());
    }

    private record Registered(UUID id, String token) {
    }

    /**
     * Reads SSE frames from a live connection.
     */
    private final class Stream implements AutoCloseable {

        private final InputStream body;
        private final LinkedBlockingQueue<String> lines = new LinkedBlockingQueue<>();

        private Stream(InputStream body) {
            this.body = body;
            Thread reader = new Thread(() -> {
                try (BufferedReader bufferedReader = new BufferedReader(
                        new InputStreamReader(body, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = bufferedReader.readLine()) != null) {
                        lines.add(line);
                    }
                } catch (IOException ex) {
                    // Stream closed by the test.
                }
            }, "sse-test-reader");
            reader.setDaemon(true);
            reader.start();
        }

        /**
         * Waits for one named event and returns its parsed data.
         *
         * @param name event name
         * @param timeout maximum wait
         * @return parsed payload, or null when the event did not arrive
         * @throws Exception when the payload cannot be parsed
         */
        private JsonNode nextEvent(String name, Duration timeout) throws Exception {
            long deadline = System.nanoTime() + timeout.toNanos();
            while (System.nanoTime() < deadline) {
                String line = lines.poll(Math.max(1L, (deadline - System.nanoTime()) / 1_000_000L),
                        TimeUnit.MILLISECONDS);
                if (line == null) {
                    return null;
                }
                if (!line.startsWith("event:")) {
                    continue;
                }
                if (!line.substring("event:".length()).trim().equals(name)) {
                    continue;
                }
                long dataDeadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
                while (System.nanoTime() < dataDeadline) {
                    String dataLine = lines.poll(2, TimeUnit.SECONDS);
                    if (dataLine == null) {
                        return null;
                    }
                    if (dataLine.startsWith("data:")) {
                        return objectMapper.readTree(dataLine.substring("data:".length()).trim());
                    }
                }
                return null;
            }
            return null;
        }

        @Override
        public void close() {
            try {
                body.close();
            } catch (IOException ex) {
                // Nothing to do.
            }
        }
    }
}
