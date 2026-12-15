package com.marketplace.trading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import com.marketplace.platform.domain.Money;
import com.marketplace.trading.application.TradingService;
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

@Tag("feature-008")
@Tag("regression")
@DisplayName("FEAT-008: orders and simulated payment")
@TestPropertySource(properties = {
        "marketplace.trading.job-initial-delay-ms=86400000",
        "marketplace.trading.job-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false"
})
class Feature008IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TradingService trading;

    private HttpTestClient http;
    private UUID category;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE ledger_entry, payment, order_rating, marketplace_order, auction, listing CASCADE");
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("AC-090, AC-184: buy-now creates one order, sets SOLD and replays idempotently")
    void buyNowCreatesOrderAndReplays() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");

        Response missingKey = http.post("/api/v1/orders", json(Map.of("listingId", listing)),
                bearer(buyer.token()));
        assertThat(missingKey.status()).as(missingKey.body()).isEqualTo(400);
        assertThat(code(missingKey)).isEqualTo("MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED");

        String key = UUID.randomUUID().toString();
        Response created = createOrder(buyer.token(), listing, key);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode order = json(created);
        assertThat(order.get("status").asText()).isEqualTo("AWAITING_PAYMENT");
        assertThat(order.get("origin").asText()).isEqualTo("BUY_NOW");
        assertThat(order.get("itemPrice").get("amountMinor").asLong()).isEqualTo(2500L);
        assertThat(order.get("fee").get("amountMinor").asLong()).isZero();
        assertThat(order.get("total").get("amountMinor").asLong()).isEqualTo(2500L);
        assertThat(Instant.parse(order.get("paymentDueAt").asText()))
                .isBetween(Instant.now().plus(47, ChronoUnit.HOURS), Instant.now().plus(49, ChronoUnit.HOURS));
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("SOLD");

        Response replay = createOrder(buyer.token(), listing, key);
        assertThat(replay.status()).as(replay.body()).isEqualTo(201);
        assertThat(json(replay).get("id").asText()).isEqualTo(order.get("id").asText());
        assertThat(count("marketplace_order")).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-091, AC-092, AC-218: payment is captured once, ledger balances and is immutable")
    void paymentLedgerAndReplay() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 1999L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));

        String key = UUID.randomUUID().toString();
        Response paid = pay(buyer.token(), order.get("id").asText(), key);
        assertThat(paid.status()).as(paid.body()).isEqualTo(200);
        assertThat(json(paid).get("status").asText()).isEqualTo("PAID");
        assertThat(json(paid).get("payment").get("provider").asText()).isEqualTo("SIMULATED");
        assertThat(json(paid).get("payment").get("status").asText()).isEqualTo("CAPTURED");
        assertThat(count("payment")).isEqualTo(1);

        Long signed = jdbc.queryForObject("""
                SELECT coalesce(sum(CASE direction WHEN 'DEBIT' THEN amount_minor ELSE -amount_minor END), 0)
                FROM ledger_entry WHERE order_id = ?::uuid
                """, Long.class, order.get("id").asText());
        assertThat(signed).isZero();
        assertThat(count("ledger_entry")).isEqualTo(2);

        Response replay = pay(buyer.token(), order.get("id").asText(), key);
        assertThat(replay.status()).as(replay.body()).isEqualTo(200);
        assertThat(count("payment")).isEqualTo(1);
        assertThat(count("ledger_entry")).isEqualTo(2);

        UUID otherListing = listing(seller.id(), "FIXED_PRICE", 3000L, "ACTIVE");
        JsonNode otherOrder = json(createOrder(buyer.token(), otherListing, UUID.randomUUID().toString()));
        Response crossOrder = pay(buyer.token(), otherOrder.get("id").asText(), key);
        assertThat(crossOrder.status()).as(crossOrder.body()).isEqualTo(409);
        assertThat(code(crossOrder)).isEqualTo("MARKETPLACE_IDEMPOTENCY_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT status FROM marketplace_order WHERE id = ?::uuid",
                String.class, otherOrder.get("id").asText())).isEqualTo("AWAITING_PAYMENT");
        assertThat(count("payment")).isEqualTo(1);

        assertThatThrownBy(() -> jdbc.update("UPDATE ledger_entry SET amount_minor = 1"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_entry"))
                .hasMessageContaining("append-only");
    }

    @Test
    @DisplayName("AC-093, AC-187: self-purchase and a second active order are rejected")
    void selfPurchaseAndAlreadySold() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");

        Response self = createOrder(seller.token(), listing, UUID.randomUUID().toString());
        assertThat(self.status()).as(self.body()).isEqualTo(403);
        assertThat(code(self)).isEqualTo("MARKETPLACE_SELF_PURCHASE");

        assertThat(createOrder(buyer.token(), listing, UUID.randomUUID().toString()).status()).isEqualTo(201);
        JsonNode buyerOrder = json(get("/api/v1/orders?role=buyer", bearer(buyer.token()))).get("content").get(0);
        Response sellerPay = pay(seller.token(), buyerOrder.get("id").asText(), UUID.randomUUID().toString());
        assertThat(sellerPay.status()).as(sellerPay.body()).isEqualTo(403);
        assertThat(code(sellerPay)).isEqualTo("MARKETPLACE_SELF_PURCHASE");
        Response second = createOrder(buyer.token(), listing, UUID.randomUUID().toString());
        assertThat(second.status()).as(second.body()).isEqualTo(409);
        assertThat(code(second)).isEqualTo("MARKETPLACE_ALREADY_SOLD");
        assertThat(count("marketplace_order")).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-094, AC-095, AC-185: expired payment is rejected and the expiry job releases the listing")
    void expiryReleasesListingAndAllowsResale() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));
        jdbc.update("UPDATE marketplace_order SET payment_due_at = now() - interval '1 minute' WHERE id = ?::uuid",
                order.get("id").asText());

        Response late = pay(buyer.token(), order.get("id").asText(), UUID.randomUUID().toString());
        assertThat(late.status()).as(late.body()).isEqualTo(409);
        assertThat(code(late)).isEqualTo("MARKETPLACE_PAYMENT_WINDOW_CLOSED");
        assertThat(jdbc.queryForObject("SELECT status FROM marketplace_order WHERE id = ?::uuid",
                String.class, order.get("id").asText())).isEqualTo("AWAITING_PAYMENT");

        assertThat(trading.expireOrders()).isEqualTo(1);
        assertThat(trading.expireOrders()).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM marketplace_order WHERE id = ?::uuid",
                String.class, order.get("id").asText())).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("ACTIVE");

        Response afterExpiry = pay(buyer.token(), order.get("id").asText(), UUID.randomUUID().toString());
        assertThat(afterExpiry.status()).as(afterExpiry.body()).isEqualTo(409);
        assertThat(code(afterExpiry)).isEqualTo("MARKETPLACE_PAYMENT_WINDOW_CLOSED");
        assertThat(count("payment")).isZero();

        JsonNode second = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));
        assertThat(second.get("status").asText()).isEqualTo("AWAITING_PAYMENT");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM marketplace_order WHERE listing_id = ?::uuid",
                Integer.class, listing.toString())).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-096, AC-186: cancel releases the listing and a paid order cannot be cancelled")
    void cancelBeforePaymentOnly() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));

        Response cancelled = post("/api/v1/orders/" + order.get("id").asText() + "/cancel", Map.of(),
                bearer(buyer.token()));
        assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);
        assertThat(json(cancelled).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("ACTIVE");
        Response secondResponse = createOrder(buyer.token(), listing, UUID.randomUUID().toString());
        assertThat(secondResponse.status()).as(secondResponse.body()).isEqualTo(201);

        JsonNode second = json(secondResponse);
        assertThat(pay(buyer.token(), second.get("id").asText(), UUID.randomUUID().toString()).status())
                .isEqualTo(200);
        Response paidCancel = post("/api/v1/orders/" + second.get("id").asText() + "/cancel", Map.of(),
                bearer(buyer.token()));
        assertThat(paidCancel.status()).as(paidCancel.body()).isEqualTo(409);
    }

    @Test
    @DisplayName("AC-097: confirm receipt and auto-completion are idempotent")
    void confirmationAndAutoCompletion() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));
        assertThat(pay(buyer.token(), order.get("id").asText(), UUID.randomUUID().toString()).status())
                .isEqualTo(200);

        Response confirmed = post("/api/v1/orders/" + order.get("id").asText() + "/confirm-receipt",
                Map.of(), bearer(buyer.token()));
        assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(200);
        assertThat(json(confirmed).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(json(confirmed).get("completedAt").isNull()).isFalse();
        Response again = post("/api/v1/orders/" + order.get("id").asText() + "/confirm-receipt",
                Map.of(), bearer(buyer.token()));
        assertThat(again.status()).as(again.body()).isEqualTo(200);
        assertThat(json(again).get("status").asText()).isEqualTo("COMPLETED");

        UUID autoListing = listing(seller.id(), "FIXED_PRICE", 3000L, "ACTIVE");
        JsonNode autoOrder = json(createOrder(buyer.token(), autoListing, UUID.randomUUID().toString()));
        assertThat(pay(buyer.token(), autoOrder.get("id").asText(), UUID.randomUUID().toString()).status())
                .isEqualTo(200);
        jdbc.update("UPDATE marketplace_order SET paid_at = now() - interval '15 days' WHERE id = ?::uuid",
                autoOrder.get("id").asText());
        assertThat(trading.autoCompleteOrders()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM marketplace_order WHERE id = ?::uuid",
                String.class, autoOrder.get("id").asText())).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("AC-098: order visibility is scoped and contact details appear only after payment")
    void visibilityAndContactGating() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered unrelated = register("unrelated");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));
        String id = order.get("id").asText();

        JsonNode buyerView = json(get("/api/v1/orders/" + id, bearer(buyer.token())));
        assertThat(buyerView.get("counterpartyContact").isNull()).isTrue();
        assertThat(json(get("/api/v1/orders/" + id, bearer(seller.token()))).get("id").asText()).isEqualTo(id);
        assertThat(get("/api/v1/orders/" + id, bearer(unrelated.token())).status()).isEqualTo(404);

        JsonNode buyerList = json(get("/api/v1/orders?role=buyer", bearer(buyer.token())));
        assertThat(buyerList.get("totalElements").asLong()).isEqualTo(1);
        assertThat(json(get("/api/v1/orders?role=seller", bearer(seller.token())))
                .get("totalElements").asLong()).isEqualTo(1);
        assertThat(json(get("/api/v1/orders?role=buyer", bearer(unrelated.token())))
                .get("totalElements").asLong()).isZero();

        assertThat(pay(buyer.token(), id, UUID.randomUUID().toString()).status()).isEqualTo(200);
        JsonNode paidView = json(get("/api/v1/orders/" + id, bearer(buyer.token())));
        assertThat(paidView.get("counterpartyContact").get("email").asText()).contains("@example.test");
        JsonNode sellerView = json(get("/api/v1/orders/" + id, bearer(seller.token())));
        assertThat(sellerView.get("counterpartyContact").get("email").asText()).contains("@example.test");

        jdbc.update("UPDATE app_user SET status = 'SUSPENDED' WHERE id = ?::uuid", seller.id().toString());
        JsonNode suspendedView = json(get("/api/v1/orders/" + id, bearer(buyer.token())));
        assertThat(suspendedView.get("counterpartyContact").isNull()).isTrue();
    }

    @Test
    @DisplayName("AC-150, AC-151, AC-152: one rating per completed order and catalog aggregate")
    void ratingRulesAndAggregate() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered unrelated = register("unrelated");
        UUID listing = listing(seller.id(), "FIXED_PRICE", 2500L, "ACTIVE");
        JsonNode order = json(createOrder(buyer.token(), listing, UUID.randomUUID().toString()));
        String id = order.get("id").asText();

        Response premature = rate(buyer.token(), id, 5);
        assertThat(premature.status()).as(premature.body()).isEqualTo(409);
        assertThat(code(premature)).isEqualTo("MARKETPLACE_RATING_NOT_ALLOWED");
        assertThat(pay(buyer.token(), id, UUID.randomUUID().toString()).status()).isEqualTo(200);
        assertThat(post("/api/v1/orders/" + id + "/confirm-receipt", Map.of(), bearer(buyer.token()))
                .status()).isEqualTo(200);

        Response invalid = rate(buyer.token(), id, 0);
        assertThat(invalid.status()).as(invalid.body()).isEqualTo(400);
        Response nonBuyer = rate(unrelated.token(), id, 5);
        assertThat(nonBuyer.status()).as(nonBuyer.body()).isEqualTo(403);
        assertThat(code(nonBuyer)).isEqualTo("MARKETPLACE_FORBIDDEN");

        Response rated = rate(buyer.token(), id, 5);
        assertThat(rated.status()).as(rated.body()).isEqualTo(201);
        assertThat(json(rated).get("stars").asInt()).isEqualTo(5);
        JsonNode orderAfter = json(get("/api/v1/orders/" + id, bearer(buyer.token())));
        assertThat(orderAfter.get("canRate").asBoolean()).isFalse();
        assertThat(orderAfter.get("rating").get("stars").asInt()).isEqualTo(5);

        Response duplicate = rate(buyer.token(), id, 4);
        assertThat(duplicate.status()).as(duplicate.body()).isEqualTo(409);
        assertThat(code(duplicate)).isEqualTo("MARKETPLACE_DUPLICATE_RATING");

        jdbc.update("UPDATE listing SET status = 'ACTIVE' WHERE id = ?::uuid", listing.toString());
        JsonNode card = json(get("/api/v1/catalog/listings?query=camera", Map.of()));
        assertThat(card.get("content").get(0).get("rating").get("average").asDouble()).isEqualTo(5.0);
        assertThat(card.get("content").get(0).get("rating").get("count").asInt()).isEqualTo(1);
        assertThat(card.get("content").get(0).get("commentCount").asInt()).isZero();
        JsonNode detail = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(detail.get("rating").get("count").asInt()).isEqualTo(1);
        assertThat(detail.get("commentCount").asInt()).isZero();
    }

    @Test
    @DisplayName("AC-095, AC-096: auction order cancellation and expiry restore the auction listing to EXPIRED")
    void auctionOrderRestoresExpiredListing() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID cancelledListing = listing(seller.id(), "AUCTION", 1000L, "ACTIVE");
        var win = trading.createAuctionWin(cancelledListing, buyer.id(), Money.eur(1500L));
        assertThat(win.isOk()).isTrue();
        String orderId = win.successValue().orElseThrow().id().toString();
        Response cancelled = post("/api/v1/orders/" + orderId + "/cancel", Map.of(), bearer(buyer.token()));
        assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                cancelledListing.toString())).isEqualTo("EXPIRED");

        UUID expiredListing = listing(seller.id(), "AUCTION", 1200L, "ACTIVE");
        var expiredWin = trading.createAuctionWin(expiredListing, buyer.id(), Money.eur(1800L));
        assertThat(expiredWin.isOk()).isTrue();
        String expiredOrderId = expiredWin.successValue().orElseThrow().id().toString();
        jdbc.update("UPDATE marketplace_order SET payment_due_at = now() - interval '1 minute' WHERE id = ?::uuid",
                expiredOrderId);
        assertThat(trading.expireOrders()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                expiredListing.toString())).isEqualTo("EXPIRED");
    }

    private Response createOrder(String token, UUID listing, String key) {
        return http.post("/api/v1/orders", json(Map.of("listingId", listing)), Map.of(
                "Authorization", "Bearer " + token, "Content-Type", "application/json",
                "Idempotency-Key", key));
    }

    private Response pay(String token, String orderId, String key) {
        return http.post("/api/v1/orders/" + orderId + "/payment", "{}", Map.of(
                "Authorization", "Bearer " + token, "Content-Type", "application/json",
                "Idempotency-Key", key));
    }

    private Response rate(String token, String orderId, int stars) {
        return http.post("/api/v1/orders/" + orderId + "/rating", json(Map.of("stars", stars)),
                jsonAuth(token));
    }

    private Response get(String path, Map<String, String> headers) {
        return http.get(path, headers);
    }

    private Response post(String path, Object body, Map<String, String> headers) {
        return http.post(path, json(body), headers);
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
        return new Registered(UUID.fromString(json.get("user").get("id").asText()), email,
                json.get("accessToken").asText());
    }

    private UUID listing(UUID sellerId, String saleMode, long priceMinor, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', ?, ?, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Vintage camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", saleMode, status,
                "FIXED_PRICE".equals(saleMode) ? priceMinor : null);
        if ("AUCTION".equals(saleMode)) {
            jdbc.update("""
                    INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at,
                        status, bid_count)
                    VALUES (?::uuid, ?, 100, now() - interval '1 hour', now() + interval '1 day', 'OPEN', 0)
                    """, id.toString(), priceMinor);
        }
        return id;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode json(Response response) {
        return objectMapper.readTree(response.body());
    }

    private String code(Response response) {
        return json(response).get("code").asText();
    }

    private long count(String table) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
        return count == null ? 0 : count;
    }

    private static Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    private static Map<String, String> jsonAuth(String token) {
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
    }

    private record Registered(UUID id, String email, String token) {
    }
}
