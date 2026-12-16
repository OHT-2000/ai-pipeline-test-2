package com.marketplace.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-006")
@Tag("regression")
@DisplayName("FEAT-006: public catalog, search and listing detail")
class Feature006IntegrationTest extends AbstractIntegrationTest {

    private static final String DESCRIPTION = "A fully working item with a detailed and honest description.";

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
        jdbc.execute("TRUNCATE TABLE ledger_entry, payment, order_rating, marketplace_order, "
                + "listing, media_upload CASCADE");
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("AC-060, AC-061, AC-062, AC-063: only active listings are browsable and filters combine")
    void catalogVisibilitySearchFiltersAndPaging() {
        UUID seller = seller("catalog", false);
        UUID activeFixed = listing(seller, "Vintage camera", "FIXED_PRICE", "ACTIVE", 2500L,
                Instant.now().minus(1, ChronoUnit.HOURS));
        UUID activeAuction = listing(seller, "Camera auction", "AUCTION", "ACTIVE", null,
                Instant.now().minus(2, ChronoUnit.HOURS));
        auction(activeAuction, 1000L, null, 200L, Instant.now().plus(2, ChronoUnit.HOURS));
        listing(seller, "Draft camera", "FIXED_PRICE", "DRAFT", 1500L, null);
        listing(seller, "Suspended camera", "FIXED_PRICE", "SUSPENDED", 1500L,
                Instant.now().minus(3, ChronoUnit.HOURS));
        listing(seller, "Archived camera", "FIXED_PRICE", "ARCHIVED", 1500L,
                Instant.now().minus(4, ChronoUnit.HOURS));
        listing(seller, "Sold camera", "FIXED_PRICE", "SOLD", 1800L,
                Instant.now().minus(5, ChronoUnit.HOURS));

        JsonNode all = ok("/api/v1/catalog/listings");
        assertThat(all.get("totalElements").asLong()).isEqualTo(2);
        assertThat(ids(all)).containsExactlyInAnyOrder(activeFixed.toString(), activeAuction.toString());
        assertThat(all.get("page").asInt()).isZero();
        assertThat(all.get("size").asInt()).isEqualTo(20);

        JsonNode search = ok("/api/v1/catalog/listings?query=cam");
        assertThat(search.get("totalElements").asLong()).isEqualTo(2);
        JsonNode shortQuery = ok("/api/v1/catalog/listings?query=c");
        assertThat(shortQuery.get("totalElements").asLong()).isEqualTo(2);
        JsonNode punctuationOnly = ok("/api/v1/catalog/listings?query=%24%24");
        assertThat(punctuationOnly.get("totalElements").asLong()).isEqualTo(2);

        JsonNode combined = ok("/api/v1/catalog/listings?category=electronics&saleMode=FIXED_PRICE"
                + "&minPriceMinor=2000&maxPriceMinor=3000");
        assertThat(ids(combined)).containsExactly(activeFixed.toString());

        JsonNode capped = ok("/api/v1/catalog/listings?size=500");
        assertThat(capped.get("size").asInt()).isEqualTo(100);

        assertInvalid("/api/v1/catalog/listings?saleMode=NOT_A_MODE");
        assertInvalid("/api/v1/catalog/listings?minPriceMinor=-1");
        assertInvalid("/api/v1/catalog/listings?postedFrom=2026-02-01&postedTo=2026-01-01");
        assertInvalid("/api/v1/catalog/listings?sort=bogus");
        assertInvalid("/api/v1/catalog/listings?category=missing-category");
    }

    @Test
    @DisplayName("AC-214, AC-215: sorting and inclusive publication date filters are deterministic")
    void sortingAndPostedRange() {
        UUID seller = seller("sort", false);
        Instant base = Instant.parse("2026-03-10T12:00:00Z");
        UUID cheap = listing(seller, "Cheap camera", "FIXED_PRICE", "ACTIVE", 1000L, base);
        UUID expensive = listing(seller, "Expensive camera", "FIXED_PRICE", "ACTIVE", 9000L,
                base.plus(1, ChronoUnit.DAYS));
        UUID ending = listing(seller, "Ending camera", "AUCTION", "ACTIVE", null,
                base.plus(2, ChronoUnit.DAYS));
        auction(ending, 5000L, null, 100L, base.plus(3, ChronoUnit.DAYS));
        jdbc.update("UPDATE listing SET created_at = ? WHERE id = ?::uuid",
                Timestamp.from(base), cheap.toString());
        jdbc.update("UPDATE listing SET created_at = ? WHERE id = ?::uuid",
                Timestamp.from(base.plus(2, ChronoUnit.DAYS)), expensive.toString());
        jdbc.update("UPDATE listing SET created_at = ? WHERE id = ?::uuid",
                Timestamp.from(base.plus(1, ChronoUnit.DAYS)), ending.toString());

        assertThat(ids(ok("/api/v1/catalog/listings?sort=price_asc")))
                .containsExactly(cheap.toString(), ending.toString(), expensive.toString());
        assertThat(ids(ok("/api/v1/catalog/listings?sort=price_desc")))
                .containsExactly(expensive.toString(), ending.toString(), cheap.toString());
        assertThat(ids(ok("/api/v1/catalog/listings?sort=newest")))
                .containsExactly(expensive.toString(), ending.toString(), cheap.toString());
        assertThat(ids(ok("/api/v1/catalog/listings?sort=ending_soon")).get(0))
                .isEqualTo(ending.toString());

        JsonNode sameDay = ok("/api/v1/catalog/listings?postedFrom=2026-03-10&postedTo=2026-03-10");
        assertThat(ids(sameDay)).containsExactly(cheap.toString());
        JsonNode fromOnly = ok("/api/v1/catalog/listings?postedFrom=2026-03-10");
        assertThat(fromOnly.get("totalElements").asLong()).isEqualTo(3);
        assertInvalid("/api/v1/catalog/listings?postedFrom=2026-03-10&postedTo=2026-03-09");
    }

    @Test
    @DisplayName("AC-064, AC-066, AC-067, AC-069: detail visibility, contact consent and anonymous flags")
    void detailVisibilityContactAndAnonymousFlags() {
        UUID sharingSeller = seller("sharing", true);
        UUID listing = listing(sharingSeller, "Vintage camera", "FIXED_PRICE", "ACTIVE", 2500L,
                Instant.now().minus(1, ChronoUnit.HOURS));
        UUID primaryMedia = image(listing, sharingSeller, "primary.png", 0, true);
        image(listing, sharingSeller, "second.png", 1, false);
        JsonNode card = ok("/api/v1/catalog/listings");
        assertThat(card.get("content").get(0).get("primaryImageUrl").asText())
                .isEqualTo("/api/v1/media/" + primaryMedia + "/content");

        JsonNode detail = ok("/api/v1/catalog/listings/" + listing);
        assertThat(detail.get("currentHighBid").isNull()).isTrue();
        assertThat(detail.get("seller").get("contact").get("email").asText()).contains("@example.test");
        assertThat(detail.get("seller").get("contact").get("phone").asText()).isEqualTo("+491234567890");
        assertThat(detail.get("canBid").asBoolean()).isFalse();
        assertThat(detail.get("canBuyNow").asBoolean()).isFalse();
        assertThat(detail.get("images").size()).isEqualTo(2);
        assertThat(detail.has("moderation")).isFalse();
        assertThat(detail.get("description").asText()).isEqualTo(DESCRIPTION);

        jdbc.update("UPDATE app_user SET contact_sharing_enabled = false WHERE id = ?::uuid",
                sharingSeller.toString());
        JsonNode hiddenContact = ok("/api/v1/catalog/listings/" + listing);
        assertThat(hiddenContact.get("seller").get("contact").isNull()).isTrue();

        UUID reserved = listing(sharingSeller, "Reserved camera", "AUCTION", "ACTIVE", null,
                Instant.now().minus(2, ChronoUnit.HOURS));
        auction(reserved, 1000L, 5000L, 100L, Instant.now().plus(2, ChronoUnit.HOURS));
        JsonNode reservedDetail = ok("/api/v1/catalog/listings/" + reserved);
        assertThat(reservedDetail.get("auction").has("reservePrice")).isFalse();

        UUID sold = listing(sharingSeller, "Sold camera", "FIXED_PRICE", "SOLD", 1800L,
                Instant.now().minus(10, ChronoUnit.HOURS));
        JsonNode soldDetail = ok("/api/v1/catalog/listings/" + sold);
        assertThat(soldDetail.get("status").asText()).isEqualTo("SOLD");
        assertThat(soldDetail.get("price").get("amountMinor").asLong()).isEqualTo(1800L);

        UUID expired = listing(sharingSeller, "Expired camera", "AUCTION", "EXPIRED", null,
                Instant.now().minus(10, ChronoUnit.HOURS));
        auction(expired, 1200L, null, 100L, Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(ok("/api/v1/catalog/listings/" + expired).get("status").asText()).isEqualTo("EXPIRED");

        assertNotFound("/api/v1/catalog/listings/" + listing(sharingSeller, "Draft camera", "FIXED_PRICE",
                "DRAFT", 1000L, null));
        assertNotFound("/api/v1/catalog/listings/" + listing(sharingSeller, "Suspended camera", "FIXED_PRICE",
                "SUSPENDED", 1000L, Instant.now().minus(1, ChronoUnit.HOURS)));
        assertNotFound("/api/v1/catalog/listings/" + listing(sharingSeller, "Archived camera", "FIXED_PRICE",
                "ARCHIVED", 1000L, Instant.now().minus(1, ChronoUnit.HOURS)));
        assertNotFound("/api/v1/catalog/listings/" + UUID.randomUUID());
    }

    @Test
    @DisplayName("AC-060, AC-062: query matches description case-insensitively")
    void searchMatchesDescription() {
        UUID seller = seller("description", false);
        UUID listing = listing(seller, "Old item", "FIXED_PRICE", "ACTIVE", 1000L,
                Instant.now().minus(1, ChronoUnit.HOURS));
        assertThat(ids(ok("/api/v1/catalog/listings?query=HONEST"))).contains(listing.toString());
        assertThat(ok("/api/v1/catalog/listings?query=zzzz").get("totalElements").asLong()).isZero();
    }

    private JsonNode ok(String path) {
        Response response = http.get(path);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    private void assertInvalid(String path) {
        Response response = http.get(path);
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_INVALID_FILTER");
    }

    private void assertNotFound(String path) {
        Response response = http.get(path);
        assertThat(response.status()).as(response.body()).isEqualTo(404);
        assertThat(objectMapper.readTree(response.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_NOT_FOUND");
    }

    private static List<String> ids(JsonNode page) {
        return java.util.stream.StreamSupport.stream(page.get("content").spliterator(), false)
                .map(node -> node.get("id").asText()).toList();
    }

    private UUID seller(String prefix, boolean sharing) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, email, password_hash, display_name, phone_e164, city,
                                      contact_sharing_enabled, status, contact_sharing_updated_at)
                VALUES (?::uuid, ?, 'hash', ?, '+491234567890', 'Berlin', ?, 'ACTIVE', now())
                """, id.toString(), prefix + "-" + id + "@example.test", "Seller " + prefix, sharing);
        return id;
    }

    private UUID listing(UUID seller, String title, String saleMode, String status, Long priceMinor,
            Instant publishedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                                     status, price_minor, published_at, suspended_reason_code, created_at,
                                     updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', ?, ?, ?, ?, ?, now(), now())
                """, id.toString(), seller.toString(), category.toString(), title, DESCRIPTION, saleMode,
                status, priceMinor, publishedAt == null ? null : Timestamp.from(publishedAt),
                "SUSPENDED".equals(status) ? "POLICY" : null);
        return id;
    }

    private void auction(UUID listing, long startMinor, Long reserveMinor, long incrementMinor,
            Instant endsAt) {
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, reserve_price_minor, min_increment_minor,
                                     starts_at, ends_at, status)
                VALUES (?::uuid, ?, ?, ?, ?, ?, 'OPEN')
                """, listing.toString(), startMinor, reserveMinor, incrementMinor,
                Timestamp.from(endsAt.isAfter(Instant.now()) ? Instant.now() : endsAt.minusSeconds(3600)),
                Timestamp.from(endsAt));
    }

    private UUID image(UUID listing, UUID owner, String name, int position, boolean primary) {
        UUID media = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size,
                                          width, height, status)
                VALUES (?::uuid, ?::uuid, ?, 'LISTING', 'image/png', 1024, 800, 600, 'READY')
                """, media.toString(), owner.toString(), "catalog/" + name);
        jdbc.update("""
                INSERT INTO listing_image (listing_id, media_id, object_key, content_type, byte_size, width,
                                           height, position, is_primary)
                VALUES (?::uuid, ?::uuid, ?, 'image/png', 1024, 800, 600, ?, ?)
                """, listing.toString(), media.toString(), "catalog/" + name, position, primary);
        return media;
    }
}
