package com.marketplace.trading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import com.marketplace.trading.application.AuctionQueryService;
import com.marketplace.trading.application.CloseDueAuctions;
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

@Tag("feature-007")
@Tag("regression")
@DisplayName("FEAT-007: auction bidding, buy-now and automatic close")
@TestPropertySource(properties = {
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000",
        "marketplace.auth.rate-limit-enabled=false"
})
class Feature007IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CloseDueAuctions closeDueAuctions;

    @Autowired
    private AuctionQueryService auctionQueryService;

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
    @DisplayName("TEST-701 / AC-070: a first bid at the start price is accepted and reported")
    void firstBidAtStartPrice() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));

        Response response = bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString());
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode body = json(response);
        assertThat(body.get("bid").get("status").asText()).isEqualTo("ACTIVE");
        assertThat(body.get("bid").get("amount").get("amountMinor").asLong()).isEqualTo(1000L);
        assertThat(body.get("currentHighBid").get("amountMinor").asLong()).isEqualTo(1000L);
        assertThat(body.get("bidCount").asInt()).isEqualTo(1);
        assertThat(body.get("minimumNextBid").get("amountMinor").asLong()).isEqualTo(1100L);
        assertThat(bidStatuses(listing)).containsExactly("ACTIVE");
        assertThat(auctionField(listing, "bid_count", Integer.class)).isEqualTo(1);

        JsonNode detail = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(detail.get("bidCount").asInt()).isEqualTo(1);
        assertThat(detail.get("currentHighBid").get("amountMinor").asLong()).isEqualTo(1000L);
        assertThat(detail.get("auction").get("currentHighBid").get("amountMinor").asLong()).isEqualTo(1000L);
    }

    @Test
    @DisplayName("TEST-702 / AC-071: a bid below the minimum is rejected with the minimum in meta")
    void bidBelowMinimum() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);

        Response tooLow = bid(bidder.token(), listing, 1099L, UUID.randomUUID().toString());
        assertThat(tooLow.status()).as(tooLow.body()).isEqualTo(409);
        JsonNode problem = json(tooLow);
        assertThat(problem.get("code").asText()).isEqualTo("MARKETPLACE_BID_TOO_LOW");
        assertThat(problem.get("meta").get("minimumAcceptableAmountMinor").asLong()).isEqualTo(1100L);
        assertThat(bidStatuses(listing)).hasSize(1);
        assertThat(auctionField(listing, "bid_count", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-703 / AC-072: the seller cannot bid on the own auction")
    void sellerCannotBid() {
        Registered seller = register("seller");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));

        Response response = bid(seller.token(), listing, 1000L, UUID.randomUUID().toString());
        assertThat(response.status()).as(response.body()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_SELF_BIDDING");
        assertThat(count("bid")).isZero();
    }

    @Test
    @DisplayName("TEST-704 / AC-073: a bid at or after endsAt is rejected even before the close job runs")
    void bidAfterEnd() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", minutes(-1));

        Response response = bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString());
        assertThat(response.status()).as(response.body()).isEqualTo(409);
        assertThat(code(response)).isEqualTo("MARKETPLACE_AUCTION_CLOSED");
        assertThat(count("bid")).isZero();
    }

    @Test
    @DisplayName("TEST-705 / AC-074: an anonymous bid request is unauthenticated")
    void anonymousBid() {
        Registered seller = register("seller");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));

        Response response = http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", Map.of("amountMinor", 1000, "currency", "EUR"))),
                Map.of("Content-Type", "application/json", "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(response.status()).as(response.body()).isEqualTo(401);
        assertThat(code(response)).isEqualTo("MARKETPLACE_UNAUTHENTICATED");
        assertThat(count("bid")).isZero();
    }

    @Test
    @DisplayName("TEST-711 / AC-080: the idempotency key is required and a replay returns the first response")
    void idempotencyRequiredAndReplayed() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));

        Response missingKey = http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", Map.of("amountMinor", 1000, "currency", "EUR"))),
                Map.of("Authorization", "Bearer " + bidder.token(), "Content-Type", "application/json"));
        assertThat(missingKey.status()).as(missingKey.body()).isEqualTo(400);
        assertThat(code(missingKey)).isEqualTo("MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED");

        String key = UUID.randomUUID().toString();
        Response first = bid(bidder.token(), listing, 1000L, key);
        assertThat(first.status()).as(first.body()).isEqualTo(201);
        Response replay = bid(bidder.token(), listing, 1000L, key);
        assertThat(replay.status()).as(replay.body()).isEqualTo(201);
        assertThat(json(replay).get("bid").get("id").asText())
                .isEqualTo(json(first).get("bid").get("id").asText());
        assertThat(count("bid")).isEqualTo(1);
        assertThat(auctionField(listing, "bid_count", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-709 / AC-078: buy-now creates an order, closes the auction and outbids existing bids")
    void buyNowOnAuction() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, 3000L, 5000L, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1200L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        var beforeSale = auctionQueryService.state(listing).successValue().orElseThrow();
        assertThat(beforeSale.reserveMet()).isFalse();
        assertThat(beforeSale.minimumNextBid().amountMinor()).isEqualTo(1300L);

        Response response = http.post("/api/v1/listings/" + listing + "/buy-now", "{}", Map.of(
                "Authorization", "Bearer " + bidder.token(), "Content-Type", "application/json",
                "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode order = json(response);
        assertThat(order.get("origin").asText()).isEqualTo("BUY_NOW");
        assertThat(order.get("itemPrice").get("amountMinor").asLong()).isEqualTo(5000L);
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("CLOSED_SOLD");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("SOLD");
        assertThat(bidStatuses(listing)).containsExactly("OUTBID");
        assertThat(count("marketplace_order")).isEqualTo(1);

        // CR-004: the public detail reports the price the auction actually sold at.
        JsonNode sold = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(sold.get("currentHighBid").get("amountMinor").asLong()).isEqualTo(5000L);
        assertThat(sold.get("auction").get("currentHighBid").get("amountMinor").asLong()).isEqualTo(5000L);
        assertThat(auctionField(listing, "final_price_minor", Long.class)).isEqualTo(5000L);

        // CR-011: the public state payload derives price, next minimum and reserve from the final sale.
        var state = auctionQueryService.state(listing).successValue().orElseThrow();
        assertThat(state.currentHighBid().amountMinor()).isEqualTo(5000L);
        assertThat(state.minimumNextBid()).isNull();
        assertThat(state.reserveMet()).isTrue();

        Response second = http.post("/api/v1/listings/" + listing + "/buy-now", "{}", Map.of(
                "Authorization", "Bearer " + bidder.token(), "Content-Type", "application/json",
                "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(second.status()).as(second.body()).isEqualTo(409);
        assertThat(count("marketplace_order")).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-080: buy-now without an Idempotency-Key is rejected before any order is created")
    void buyNowRequiresIdempotencyKey() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = auction(seller.id(), 1000L, null, 5000L, 100L, "OPEN", "ACTIVE", hours(2));

        Response response = http.post("/api/v1/listings/" + listing + "/buy-now", "{}",
                Map.of("Authorization", "Bearer " + buyer.token(), "Content-Type", "application/json"));
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(code(response)).isEqualTo("MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED");
        assertThat(count("marketplace_order")).isZero();
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("TEST-710 / AC-079: buy-now without a configured price is unavailable")
    void buyNowWithoutPrice() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));

        Response response = http.post("/api/v1/listings/" + listing + "/buy-now", "{}", Map.of(
                "Authorization", "Bearer " + buyer.token(), "Content-Type", "application/json",
                "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(response.status()).as(response.body()).isEqualTo(409);
        assertThat(code(response)).isEqualTo("MARKETPLACE_BUY_NOW_UNAVAILABLE");
        assertThat(count("marketplace_order")).isZero();
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("TEST-707 / AC-076: closing above the reserve creates exactly one auction-win order")
    void closeAboveReserve() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, 1500L, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1500L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());

        CloseDueAuctions.JobResult first = closeDueAuctions.runOnce();
        assertThat(first.claimedCount()).isEqualTo(1);
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("CLOSED_SOLD");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("SOLD");
        assertThat(bidStatuses(listing)).containsExactly("WON");
        assertThat(count("marketplace_order")).isEqualTo(1);
        JsonNode order = jdbc.queryForObject("""
                SELECT origin, sale_mode, item_price_minor FROM marketplace_order WHERE listing_id = ?::uuid
                """, (rs, row) -> objectMapper.readTree("{\"origin\":\"" + rs.getString("origin")
                + "\",\"saleMode\":\"" + rs.getString("sale_mode")
                + "\",\"price\":" + rs.getLong("item_price_minor") + "}"), listing.toString());
        assertThat(order.get("origin").asText()).isEqualTo("AUCTION_WIN");
        assertThat(order.get("saleMode").asText()).isEqualTo("AUCTION");
        assertThat(order.get("price").asLong()).isEqualTo(1500L);

        CloseDueAuctions.JobResult second = closeDueAuctions.runOnce();
        assertThat(second.claimedCount()).isZero();
        assertThat(count("marketplace_order")).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-708 / AC-077: closing below the reserve expires the listing without an order")
    void closeBelowReserve() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, 5000L, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1200L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());

        CloseDueAuctions.JobResult result = closeDueAuctions.runOnce();
        assertThat(result.claimedCount()).isEqualTo(1);
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("CLOSED_UNSOLD");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("EXPIRED");
        assertThat(count("marketplace_order")).isZero();
        assertThat(count("ledger_entry")).isZero();
        assertThat(bidStatuses(listing)).containsExactly("LOST");
    }

    @Test
    @DisplayName("TEST-715 / AC-065: the detail exposes reserveMet but never the reserve amount")
    void reserveIsNotExposed() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, 5000L, null, 100L, "OPEN", "ACTIVE", hours(2));

        JsonNode detail = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(detail.get("reserveMet").asBoolean()).isFalse();
        assertThat(detail.get("auction").has("reservePrice")).isFalse();
        assertThat(detail.toString()).doesNotContain("5000");

        assertThat(bid(bidder.token(), listing, 5000L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        JsonNode afterBid = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(afterBid.get("reserveMet").asBoolean()).isTrue();
        assertThat(afterBid.get("auction").has("reservePrice")).isFalse();

        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());
        JsonNode ended = json(get("/api/v1/catalog/listings/" + listing, Map.of()));
        assertThat(ended.get("timeRemainingSeconds").asLong()).isZero();
    }

    @Test
    @DisplayName("TEST-717 / AC-181: every close run records one job run and the second run claims nothing")
    void closeJobRunRows() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());

        assertThat(closeDueAuctions.runOnce().claimedCount()).isEqualTo(1);
        assertThat(closeDueAuctions.runOnce().claimedCount()).isZero();

        assertThat(count("scheduled_job_run")).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT claimed_count FROM scheduled_job_run WHERE job_name = 'auction-close'
                ORDER BY id LIMIT 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT claimed_count FROM scheduled_job_run WHERE job_name = 'auction-close'
                ORDER BY id DESC LIMIT 1
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM scheduled_job_run WHERE failed_count = 0 AND status = 'SUCCESS'
                """, Integer.class)).isEqualTo(2);
        assertThat(count("marketplace_order")).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-718 / AC-182: bidding or buying on a hidden listing is not found")
    void hiddenListingsAreNotFound() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        for (String status : new String[] {"DRAFT", "SUSPENDED", "ARCHIVED"}) {
            UUID listing = auction(seller.id(), 1000L, null, 5000L, 100L, "OPEN", status, hours(2));
            Response bidResponse = bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString());
            assertThat(bidResponse.status()).as(bidResponse.body()).isEqualTo(404);
            assertThat(code(bidResponse)).isEqualTo("MARKETPLACE_NOT_FOUND");

            Response buyResponse = http.post("/api/v1/listings/" + listing + "/buy-now", "{}", Map.of(
                    "Authorization", "Bearer " + bidder.token(), "Content-Type", "application/json",
                    "Idempotency-Key", UUID.randomUUID().toString()));
            assertThat(buyResponse.status()).as(buyResponse.body()).isEqualTo(404);
            assertThat(code(buyResponse)).isEqualTo("MARKETPLACE_NOT_FOUND");
        }
        assertThat(count("bid")).isZero();
        assertThat(count("marketplace_order")).isZero();
    }

    @Test
    @DisplayName("TEST-719 / AC-183: a suspended bidder is rejected and no bid row is created")
    void suspendedBidder() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        jdbc.update("UPDATE app_user SET status = 'SUSPENDED' WHERE id = ?::uuid", bidder.id().toString());

        Response response = bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString());
        assertThat(response.status()).as(response.body()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_ACCOUNT_SUSPENDED");
        assertThat(count("bid")).isZero();
    }

    @Test
    @DisplayName("TEST-720 / AC-216: auction terms are locked after the first bid while content edits succeed")
    void auctionTermsLockedAfterBid() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        Instant endsAt = hours(2);
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", endsAt);
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        int version = jdbc.queryForObject("SELECT version FROM listing WHERE id = ?::uuid", Integer.class,
                listing.toString());

        Response locked = put("/api/v1/listings/" + listing + "?version=" + version,
                auctionBody("Changed title", 2000L, 100L, endsAt.plus(1, ChronoUnit.HOURS), version),
                seller.token());
        assertThat(locked.status()).as(locked.body()).isEqualTo(409);
        assertThat(code(locked)).isEqualTo("MARKETPLACE_AUCTION_TERMS_LOCKED");
        assertThat(auctionField(listing, "start_price_minor", Long.class)).isEqualTo(1000L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_revision WHERE listing_id = ?::uuid",
                Integer.class, listing.toString())).isZero();

        int unchangedVersion = jdbc.queryForObject("SELECT version FROM listing WHERE id = ?::uuid",
                Integer.class, listing.toString());
        Response contentEdit = put("/api/v1/listings/" + listing + "?version=" + unchangedVersion,
                auctionBody("Renamed vintage camera", 1000L, 100L, endsAt, unchangedVersion),
                seller.token());
        assertThat(contentEdit.status()).as(contentEdit.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT title FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("Renamed vintage camera");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_revision WHERE listing_id = ?::uuid",
                Integer.class, listing.toString())).isEqualTo(1);
        assertThat(auctionField(listing, "start_price_minor", Long.class)).isEqualTo(1000L);
    }

    @Test
    @DisplayName("TEST-721 / AC-217: a suspended listing closes unsold without an order or fee")
    void suspendedListingClosesUnsold() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        jdbc.update("""
                UPDATE listing SET status = 'SUSPENDED', suspended_reason_code = 'MISLEADING',
                    updated_at = now() WHERE id = ?::uuid
                """, listing.toString());
        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());

        CloseDueAuctions.JobResult result = closeDueAuctions.runOnce();
        assertThat(result.claimedCount()).isEqualTo(1);
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("CLOSED_UNSOLD");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("SUSPENDED");
        assertThat(count("marketplace_order")).isZero();
        assertThat(count("ledger_entry")).isZero();
        assertThat(bidStatuses(listing)).containsExactly("LOST");
        assertThat(count("scheduled_job_run")).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-065, AC-070: the public bid history is paginated and masks bidder identity")
    void publicBidHistoryMasksBidders() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);
        assertThat(bid(bidder.token(), listing, 1100L, UUID.randomUUID().toString()).status()).isEqualTo(201);

        Response response = get("/api/v1/catalog/listings/" + listing + "/bids", Map.of());
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        JsonNode page = json(response);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        JsonNode newest = page.get("content").get(0);
        assertThat(newest.get("amount").get("amountMinor").asLong()).isEqualTo(1100L);
        assertThat(newest.get("bidderDisplayName").asText()).startsWith("T").contains("***");
        assertThat(response.body()).doesNotContain("@example.test").doesNotContain(bidder.id().toString());
    }

    @Test
    @DisplayName("AC-071: bid identity and amount are immutable in the database")
    void bidRowsAreImmutable() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", hours(2));
        assertThat(bid(bidder.token(), listing, 1000L, UUID.randomUUID().toString()).status()).isEqualTo(201);

        assertThatThrownBy(() -> jdbc.update("UPDATE bid SET amount_minor = 2000"))
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM bid"))
                .hasMessageContaining("append-only");
    }

    @Test
    @DisplayName("AC-076: a close without any bid expires the listing and creates no order")
    void closeWithoutBids() {
        Registered seller = register("seller");
        UUID listing = auction(seller.id(), 1000L, null, null, 100L, "OPEN", "ACTIVE", minutes(-1));
        jdbc.update("UPDATE auction SET ends_at = now() - interval '1 minute' WHERE listing_id = ?::uuid",
                listing.toString());

        assertThat(closeDueAuctions.runOnce().claimedCount()).isEqualTo(1);
        assertThat(auctionField(listing, "status", String.class)).isEqualTo("CLOSED_UNSOLD");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                listing.toString())).isEqualTo("EXPIRED");
        assertThat(count("marketplace_order")).isZero();
    }

    private Response bid(String token, UUID listing, long amountMinor, String key) {
        return http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", Map.of("amountMinor", amountMinor, "currency", "EUR"))),
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Idempotency-Key", key));
    }

    private Response put(String path, Object body, String token) {
        return http.exchange("PUT", path, Map.of("Authorization", "Bearer " + token,
                "Content-Type", "application/json"), json(body));
    }

    private Map<String, Object> auctionBody(String title, long startPriceMinor, long incrementMinor,
            Instant endsAt, int version) {
        Map<String, Object> auction = new LinkedHashMap<>();
        auction.put("startPrice", Map.of("amountMinor", startPriceMinor, "currency", "EUR"));
        auction.put("minimumIncrement", Map.of("amountMinor", incrementMinor, "currency", "EUR"));
        auction.put("endsAt", endsAt.toString());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "A fully working vintage camera with a leather case.");
        body.put("categoryId", category.toString());
        body.put("condition", "GOOD");
        body.put("saleMode", "AUCTION");
        body.put("auction", auction);
        body.put("version", version);
        return body;
    }

    private UUID auction(UUID sellerId, long startPriceMinor, Long reservePriceMinor, Long buyNowPriceMinor,
            long incrementMinor, String auctionStatus, String listingStatus, Instant endsAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, suspended_reason_code, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'AUCTION', ?, NULL, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Vintage camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", listingStatus,
                "SUSPENDED".equals(listingStatus) ? "MISLEADING" : null);
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, reserve_price_minor, buy_now_price_minor,
                    min_increment_minor, starts_at, ends_at, status, bid_count)
                VALUES (?::uuid, ?, ?, ?, ?, now() - interval '1 hour', ?, ?, 0)
                """, id.toString(), startPriceMinor, reservePriceMinor, buyNowPriceMinor, incrementMinor,
                java.sql.Timestamp.from(endsAt), auctionStatus);
        return id;
    }

    private <T> T auctionField(UUID listingId, String column, Class<T> type) {
        return jdbc.queryForObject("SELECT " + column + " FROM auction WHERE listing_id = ?::uuid", type,
                listingId.toString());
    }

    private java.util.List<String> bidStatuses(UUID listingId) {
        return jdbc.queryForList("SELECT status FROM bid WHERE listing_id = ?::uuid ORDER BY placed_at, id",
                String.class, listingId.toString());
    }

    private Response get(String path, Map<String, String> headers) {
        return http.get(path, headers);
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

    private static Instant hours(long hours) {
        return Instant.now().plus(hours, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
    }

    private static Instant minutes(long minutes) {
        return Instant.now().plus(minutes, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
    }

    private record Registered(UUID id, String email, String token) {
    }
}
