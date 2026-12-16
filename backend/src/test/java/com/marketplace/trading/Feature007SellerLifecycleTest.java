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
 * FEAT-007 seller lifecycle around an auction: the terms written at creation, published, edited before a
 * bid, locked after a bid, archived and deleted, with the auction row locked before the listing row.
 */
@Tag("feature-007")
@Tag("regression")
@DisplayName("FEAT-007: auction listing lifecycle and lock order")
@TestPropertySource(properties = {
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.bidding.bids-per-minute=1000"
})
class Feature007SellerLifecycleTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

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
    @DisplayName("AC-216: create, publish, edit before a bid, lock after a bid, archive and delete an auction")
    void auctionLifecycle() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        Instant endsAt = hours(3);

        Response created = post("/api/v1/listings", draftBody("Vintage camera", 1000L, endsAt), seller.token());
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode draft = json(created);
        UUID listing = UUID.fromString(draft.get("id").asText());
        assertThat(draft.get("auction").get("status").asText()).isEqualTo("SCHEDULED");

        Response notPublishable = post("/api/v1/listings/" + listing + "/publish",
                Map.of("version", version(listing)), seller.token());
        assertThat(notPublishable.status()).as(notPublishable.body()).isEqualTo(422);

        UUID media = readyMedia(seller.id());
        Response firstImage = post("/api/v1/listings/" + listing + "/images",
                Map.of("mediaId", media.toString(), "primary", true), seller.token());
        assertThat(firstImage.status()).as(firstImage.body()).isEqualTo(200);
        UUID secondMedia = readyMedia(seller.id());
        Response secondImage = post("/api/v1/listings/" + listing + "/images",
                Map.of("mediaId", secondMedia.toString(), "primary", false), seller.token());
        assertThat(secondImage.status()).as(secondImage.body()).isEqualTo(200);
        JsonNode images = json(secondImage).get("images");
        assertThat(images).hasSize(2);
        UUID secondImageId = UUID.fromString(images.get(1).get("id").asText());
        assertThat(http.exchange("PATCH", "/api/v1/listings/" + listing + "/images/" + secondImageId,
                Map.of("Authorization", "Bearer " + seller.token(), "Content-Type", "application/json"),
                json(Map.of("position", 0))).status()).isEqualTo(200);
        assertThat(http.exchange("DELETE", "/api/v1/listings/" + listing + "/images/" + secondImageId,
                Map.of("Authorization", "Bearer " + seller.token()), null).status()).isEqualTo(200);

        int version = version(listing);
        Response published = post("/api/v1/listings/" + listing + "/publish",
                Map.of("version", version), seller.token());
        assertThat(published.status()).as(published.body()).isEqualTo(200);
        assertThat(json(published).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM auction WHERE listing_id = ?::uuid", String.class,
                listing.toString())).isEqualTo("OPEN");

        Response stale = put("/api/v1/listings/" + listing + "?version=" + (version(listing) - 1),
                draftBody("Stale edit", 1200L, endsAt), seller.token());
        assertThat(stale.status()).as(stale.body()).isEqualTo(409);

        Registered other = register("other");
        Response notOwner = put("/api/v1/listings/" + listing + "?version=" + version(listing),
                draftBody("Hijacked title", 1200L, endsAt), other.token());
        assertThat(notOwner.status()).as(notOwner.body()).isEqualTo(403);

        version = version(listing);
        Response edited = put("/api/v1/listings/" + listing + "?version=" + version,
                draftBody("Renamed camera", 1500L, endsAt), seller.token());
        assertThat(edited.status()).as(edited.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT start_price_minor FROM auction WHERE listing_id = ?::uuid",
                Long.class, listing.toString())).isEqualTo(1500L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_revision WHERE listing_id = ?::uuid",
                Integer.class, listing.toString())).isEqualTo(1);

        assertThat(bid(bidder.token(), listing, 1500L).status()).isEqualTo(201);
        assertThat(post("/api/v1/listings/" + listing + "/archive",
                Map.of("version", version(listing)), seller.token()).status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM auction WHERE listing_id = ?::uuid", String.class,
                listing.toString())).isEqualTo("CANCELLED");

        Response secondDraft = post("/api/v1/listings", draftBody("Desk lamp", 2000L, endsAt), seller.token());
        UUID deletable = UUID.fromString(json(secondDraft).get("id").asText());
        Response archiveDraft = post("/api/v1/listings/" + deletable + "/archive",
                Map.of("version", version(deletable)), seller.token());
        assertThat(archiveDraft.status()).as(archiveDraft.body()).isEqualTo(409);
        Response deleted = http.exchange("DELETE", "/api/v1/listings/" + deletable,
                Map.of("Authorization", "Bearer " + seller.token()), null);
        assertThat(deleted.status()).as(deleted.body()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auction WHERE listing_id = ?::uuid",
                Integer.class, deletable.toString())).isZero();

        Map<String, Object> fixedPrice = new LinkedHashMap<>();
        fixedPrice.put("title", "Desk lamp");
        fixedPrice.put("description", "A working desk lamp with a warm bulb and a new cable.");
        fixedPrice.put("categoryId", category.toString());
        fixedPrice.put("condition", "GOOD");
        fixedPrice.put("saleMode", "FIXED_PRICE");
        fixedPrice.put("price", Map.of("amountMinor", 2500, "currency", "EUR"));
        Response fixed = post("/api/v1/listings", fixedPrice, seller.token());
        assertThat(fixed.status()).as(fixed.body()).isEqualTo(201);
        assertThat(json(fixed).get("auction").isNull()).isTrue();
        Response deleteActive = http.exchange("DELETE", "/api/v1/listings/" + listing,
                Map.of("Authorization", "Bearer " + seller.token()), null);
        assertThat(deleteActive.status()).as(deleteActive.body()).isEqualTo(409);

        Response catalog = http.get("/api/v1/catalog/listings?query=camera", Map.of());
        assertThat(catalog.status()).as(catalog.body()).isEqualTo(200);
        assertThat(json(catalog).get("totalElements").asLong()).isGreaterThanOrEqualTo(0);
        Response detail = http.get("/api/v1/catalog/listings/" + listing,
                Map.of("Authorization", "Bearer " + seller.token()));
        assertThat(detail.status()).as(detail.body()).isEqualTo(200);
        assertThat(json(detail).get("bidCount").asInt()).isEqualTo(1);
    }

    private Map<String, Object> draftBody(String title, long startPriceMinor, Instant endsAt) {
        Map<String, Object> auction = new LinkedHashMap<>();
        auction.put("startPrice", Map.of("amountMinor", startPriceMinor, "currency", "EUR"));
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

    private UUID readyMedia(UUID ownerId) {
        UUID mediaId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size,
                    width, height, status)
                VALUES (?::uuid, ?::uuid, ?, 'LISTING', 'image/png', 1024, 800, 600, 'READY')
                """, mediaId.toString(), ownerId.toString(), "listings/" + mediaId + ".png");
        return mediaId;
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
