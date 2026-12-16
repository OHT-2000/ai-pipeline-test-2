package com.marketplace.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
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

@Tag("feature-007")
@DisplayName("FEAT-007: bid rate limit")
@TestPropertySource(properties = {
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.bidding.bids-per-minute=2"
})
class Feature007RateLimitTest extends AbstractIntegrationTest {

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
                    scheduled_job_run, idempotency_key CASCADE
                """);
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("TEST-716 / AC-180: exceeding the bid rate limit returns 429 with Retry-After and stores no bid")
    void bidRateLimit() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id());

        assertThat(bid(bidder.token(), listing, 1000L).status()).isEqualTo(201);
        assertThat(bid(bidder.token(), listing, 1100L).status()).isEqualTo(201);

        Response limited = bid(bidder.token(), listing, 1200L);
        assertThat(limited.status()).as(limited.body()).isEqualTo(429);
        JsonNode problem = json(limited);
        assertThat(problem.get("code").asText()).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(limited.header("Retry-After")).isNotNull();
        assertThat(Integer.parseInt(limited.header("Retry-After"))).isBetween(1, 60);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bid WHERE listing_id = ?::uuid", Integer.class,
                listing.toString())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT bid_count FROM auction WHERE listing_id = ?::uuid",
                Integer.class, listing.toString())).isEqualTo(2);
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
}
