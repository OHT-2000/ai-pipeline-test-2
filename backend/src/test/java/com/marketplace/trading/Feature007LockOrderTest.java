package com.marketplace.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/**
 * CR-001: every writer must take the auction row before the listing row, otherwise a first bid racing a
 * seller edit/publish/archive/delete deadlocks (SQLSTATE 40P01).
 */
@Tag("feature-007")
@Tag("regression")
@DisplayName("FEAT-007: auction-then-listing lock order under concurrent seller writes")
@TestPropertySource(properties = {
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.bidding.bids-per-minute=1000"
})
class Feature007LockOrderTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final int ROUNDS = 8;

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private HttpTestClient http;
    private UUID category;

    @BeforeEach
    void setUp() {
        jdbc.execute("""
                TRUNCATE TABLE bid, ledger_entry, payment, order_rating, marketplace_order, auction, listing,
                    listing_image, media_upload, scheduled_job_run, idempotency_key CASCADE
                """);
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("CR-001: a bid racing a seller edit completes without a deadlock")
    void bidRacesSellerUpdate() throws Exception {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        Instant endsAt = hours(2);
        UUID listing = auction(seller.id(), "ACTIVE", "OPEN", endsAt);

        for (int round = 0; round < ROUNDS; round++) {
            int version = version(listing);
            long amount = 1000L + (round + 1L) * 1000L;
            String title = "Renamed camera " + round;
            runConcurrently(
                    () -> bid(bidder.token(), listing, amount),
                    () -> put("/api/v1/listings/" + listing + "?version=" + version,
                            auctionBody(title, endsAt), seller.token()));
        }
    }

    @Test
    @DisplayName("CR-001: a bid racing a seller archive completes without a deadlock")
    void bidRacesSellerArchive() throws Exception {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        for (int round = 0; round < ROUNDS; round++) {
            UUID listing = auction(seller.id(), "ACTIVE", "OPEN", hours(2));
            int version = version(listing);
            runConcurrently(
                    () -> bid(bidder.token(), listing, 1000L),
                    () -> post("/api/v1/listings/" + listing + "/archive",
                            Map.of("version", version), seller.token()));
        }
    }

    @Test
    @DisplayName("CR-001: a bid racing a seller publish completes without a deadlock")
    void bidRacesSellerPublish() throws Exception {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        for (int round = 0; round < ROUNDS; round++) {
            UUID listing = auction(seller.id(), "DRAFT", "SCHEDULED", hours(2));
            attachImage(listing, seller.id());
            int version = version(listing);
            runConcurrently(
                    () -> bid(bidder.token(), listing, 1000L),
                    () -> post("/api/v1/listings/" + listing + "/publish",
                            Map.of("version", version), seller.token()));
        }
    }

    @Test
    @DisplayName("CR-001: a bid racing a seller delete completes without a deadlock")
    void bidRacesSellerDelete() throws Exception {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        for (int round = 0; round < ROUNDS; round++) {
            UUID listing = auction(seller.id(), "DRAFT", "SCHEDULED", hours(2));
            runConcurrently(
                    () -> bid(bidder.token(), listing, 1000L),
                    () -> http.exchange("DELETE", "/api/v1/listings/" + listing,
                            Map.of("Authorization", "Bearer " + seller.token()), null));
        }
    }

    private void runConcurrently(Callable<Response> bidCall, Callable<Response> sellerCall) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Response> bidFuture = pool.submit(() -> {
                barrier.await(15, TimeUnit.SECONDS);
                return bidCall.call();
            });
            Future<Response> sellerFuture = pool.submit(() -> {
                barrier.await(15, TimeUnit.SECONDS);
                return sellerCall.call();
            });
            Response bidResponse = bidFuture.get(60, TimeUnit.SECONDS);
            Response sellerResponse = sellerFuture.get(60, TimeUnit.SECONDS);
            assertNoDeadlock("bid", bidResponse);
            assertNoDeadlock("seller", sellerResponse);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertNoDeadlock(String actor, Response response) {
        assertThat(response.status()).as(actor + ": " + response.body()).isLessThan(500);
        assertThat(response.body() == null ? "" : response.body()).doesNotContain("40P01")
                .doesNotContainIgnoringCase("deadlock");
    }

    private Response bid(String token, UUID listing, long amountMinor) {
        return http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", Map.of("amountMinor", amountMinor, "currency", "EUR"))),
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Idempotency-Key", UUID.randomUUID().toString()));
    }

    private Response put(String path, Object body, String token) {
        return http.exchange("PUT", path, Map.of("Authorization", "Bearer " + token,
                "Content-Type", "application/json"), json(body));
    }

    private Response post(String path, Object body, String token) {
        return http.post(path, json(body), Map.of("Authorization", "Bearer " + token,
                "Content-Type", "application/json"));
    }

    private int version(UUID listingId) {
        Integer version = jdbc.queryForObject("SELECT version FROM listing WHERE id = ?::uuid",
                Integer.class, listingId.toString());
        return version == null ? 0 : version;
    }

    private Map<String, Object> auctionBody(String title, Instant endsAt) {
        Map<String, Object> auction = new LinkedHashMap<>();
        auction.put("startPrice", Map.of("amountMinor", 1000, "currency", "EUR"));
        auction.put("minimumIncrement", Map.of("amountMinor", 100, "currency", "EUR"));
        auction.put("endsAt", endsAt.toString());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "A fully working vintage camera with a leather case.");
        body.put("categoryId", category.toString());
        body.put("condition", "GOOD");
        body.put("saleMode", "AUCTION");
        body.put("auction", auction);
        return body;
    }

    private UUID auction(UUID sellerId, String listingStatus, String auctionStatus, Instant endsAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'AUCTION', ?, NULL,
                    CASE WHEN ? = 'DRAFT' THEN NULL ELSE now() END, now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Vintage camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", listingStatus, listingStatus);
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at,
                    status, bid_count)
                VALUES (?::uuid, 1000, 100, now() - interval '1 hour', ?, ?, 0)
                """, id.toString(), java.sql.Timestamp.from(endsAt), auctionStatus);
        return id;
    }

    private void attachImage(UUID listingId, UUID ownerId) {
        UUID mediaId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size,
                    width, height, status)
                VALUES (?::uuid, ?::uuid, ?, 'LISTING', 'image/png', 1024, 800, 600, 'ATTACHED')
                """, mediaId.toString(), ownerId.toString(), "listings/" + mediaId + ".png");
        jdbc.update("""
                INSERT INTO listing_image (id, listing_id, media_id, object_key, content_type, byte_size,
                    width, height, position, is_primary)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, 'image/png', 1024, 800, 600, 0, true)
                """, UUID.randomUUID().toString(), listingId.toString(), mediaId.toString(),
                "listings/" + mediaId + ".png");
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

    private static Instant hours(long hours) {
        return Instant.now().plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
    }

    private record Registered(UUID id, String token) {
    }
}
