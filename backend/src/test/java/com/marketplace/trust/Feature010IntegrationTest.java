package com.marketplace.trust;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.sql.SQLException;
import java.sql.Timestamp;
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

@Tag("feature-010")
@Tag("regression")
@DisplayName("FEAT-010: reports, takedown, suspension and audit")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.moderation.reports-per-day=3"
})
class Feature010IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final String PHONE = "+4915112345678";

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
        jdbc.execute("TRUNCATE TABLE report, moderation_action, bid, auction, listing CASCADE");
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("TEST-1001 / AC-110: reporting twice returns 201 then 409 and stores one open report")
    void reportTwiceIsRejected() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");

        Response created = report(reporter.token(), listing, "SPAM", "  Duplicate listings  ");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode body = json(created);
        assertThat(body.get("status").asText()).isEqualTo("OPEN");
        assertThat(body.get("id").asText()).isNotBlank();
        assertThat(body.get("createdAt").asText()).isNotBlank();

        Response duplicate = report(reporter.token(), listing, "FRAUD", null);
        assertThat(duplicate.status()).as(duplicate.body()).isEqualTo(409);
        assertThat(code(duplicate)).isEqualTo("MARKETPLACE_DUPLICATE_REPORT");
        assertThat(countReports(listing)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT details FROM report WHERE listing_id = ?::uuid", String.class,
                listing.toString())).isEqualTo("Duplicate listings");

        assertThat(http.post("/api/v1/reports", json(Map.of("listingId", listing, "reasonCode", "SPAM")),
                Map.of("Content-Type", "application/json")).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("TEST-1002 / AC-111: reporting your own listing is forbidden and validation is enforced")
    void ownListingAndValidationAreRejected() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        UUID own = fixedPriceListing(seller.id(), "ACTIVE");

        Response self = report(seller.token(), own, "SPAM", null);
        assertThat(self.status()).as(self.body()).isEqualTo(403);
        assertThat(code(self)).isEqualTo("MARKETPLACE_SELF_MODERATION");
        assertThat(countReports(own)).isZero();

        Response unknownReason = report(reporter.token(), own, "NOT_A_REASON", null);
        assertThat(unknownReason.status()).as(unknownReason.body()).isEqualTo(400);
        assertThat(code(unknownReason)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(json(unknownReason).get("errors").get(0).get("field").asText()).isEqualTo("reasonCode");

        Response missingReason = report(reporter.token(), own, null, null);
        assertThat(missingReason.status()).as(missingReason.body()).isEqualTo(400);

        Response longDetails = report(reporter.token(), own, "SPAM", "x".repeat(1001));
        assertThat(longDetails.status()).as(longDetails.body()).isEqualTo(400);
        assertThat(json(longDetails).get("errors").get(0).get("field").asText()).isEqualTo("details");

        UUID draft = fixedPriceListing(seller.id(), "DRAFT");
        assertThat(report(reporter.token(), draft, "SPAM", null).status()).isEqualTo(404);
        UUID suspended = fixedPriceListing(seller.id(), "SUSPENDED");
        assertThat(report(reporter.token(), suspended, "SPAM", null).status()).isEqualTo(404);
        assertThat(report(reporter.token(), UUID.randomUUID(), "SPAM", null).status()).isEqualTo(404);
        assertThat(countReports(own)).isZero();
    }

    @Test
    @DisplayName("TEST-1003 / AC-112: hiding removes a listing from the catalog, blocks trade and hides contact")
    void hideRemovesListingAndBlocksTrade() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");
        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");
        String token = listing.toString().substring(0, 8);

        JsonNode visible = json(get("/api/v1/catalog/listings?query=" + token, null));
        assertThat(visible.get("totalElements").asLong()).isEqualTo(1);

        Response hidden = post("/api/v1/moderation/listings/" + listing + "/hide",
                Map.of("reasonCode", "FRAUD", "notes", "Counterfeit goods"), moderator.token());
        assertThat(hidden.status()).as(hidden.body()).isEqualTo(200);
        assertThat(json(hidden).get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(json(hidden).get("listingId").asText()).isEqualTo(listing.toString());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, suspended_reason_code FROM listing WHERE id = ?::uuid", listing.toString());
        assertThat(row.get("status")).isEqualTo("SUSPENDED");
        assertThat(row.get("suspended_reason_code")).isEqualTo("FRAUD");

        assertThat(json(get("/api/v1/catalog/listings?query=" + token, null)).get("totalElements").asLong())
                .isZero();
        assertThat(get("/api/v1/catalog/listings/" + listing, null).status()).isEqualTo(404);
        assertThat(get("/api/v1/catalog/listings/" + listing, buyer.token()).status()).isEqualTo(404);

        Response blockedOrder = http.post("/api/v1/orders", json(Map.of("listingId", listing)),
                Map.of("Authorization", "Bearer " + buyer.token(), "Content-Type", "application/json",
                        "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(blockedOrder.status()).as(blockedOrder.body()).isEqualTo(404);
        assertThat(count("marketplace_order")).isZero();

        UUID auction = auctionListing(seller.id(), "ACTIVE", "OPEN", Instant.now().minus(1, ChronoUnit.HOURS),
                Instant.now().plus(1, ChronoUnit.DAYS));
        assertThat(bid(buyer.token(), auction, 5000L).status()).isEqualTo(201);
        Response auctionHidden = post("/api/v1/moderation/listings/" + auction + "/hide",
                Map.of("reasonCode", "PROHIBITED_ITEM"), moderator.token());
        assertThat(auctionHidden.status()).as(auctionHidden.body()).isEqualTo(200);
        assertThat(bid(buyer.token(), auction, 6000L).status()).isEqualTo(404);
        Response blockedBuyNow = http.post("/api/v1/listings/" + auction + "/buy-now", "{}",
                Map.of("Authorization", "Bearer " + buyer.token(), "Content-Type", "application/json",
                        "Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(blockedBuyNow.status()).as(blockedBuyNow.body()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT status FROM auction WHERE listing_id = ?::uuid", String.class,
                auction.toString())).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM bid WHERE listing_id = ?::uuid", String.class,
                auction.toString())).isEqualTo("LOST");
        Map<String, Object> cancelledAuction = jdbc.queryForMap("""
                SELECT current_high_bid_id, bid_count FROM auction WHERE listing_id = ?::uuid
                """, auction.toString());
        assertThat(cancelledAuction.get("current_high_bid_id")).isNull();
        assertThat(((Number) cancelledAuction.get("bid_count")).intValue()).isZero();

        Registered sharedSeller = register("shared");
        UUID sold = fixedPriceListing(sharedSeller.id(), "SOLD");
        enableContactSharing(sharedSeller);
        JsonNode beforeSuspend = json(get("/api/v1/catalog/listings/" + sold, null));
        assertThat(beforeSuspend.get("seller").get("contact").get("email").asText())
                .isEqualTo(sharedSeller.email());

        Response suspended = post("/api/v1/moderation/users/" + sharedSeller.id() + "/suspend",
                Map.of("reasonCode", "FRAUD"), moderator.token());
        assertThat(suspended.status()).as(suspended.body()).isEqualTo(200);
        JsonNode afterSuspend = json(get("/api/v1/catalog/listings/" + sold, null));
        assertThat(afterSuspend.get("seller").get("contact").isNull()).isTrue();
        assertThat(afterSuspend.get("seller").get("displayName").asText()).isNotBlank();
        assertThat(afterSuspend.toString()).doesNotContain(sharedSeller.email()).doesNotContain(PHONE);
    }

    @Test
    @DisplayName("TEST-1004 / AC-113: non-moderators are forbidden and moderators cannot act on their own listing")
    void nonModeratorAndSelfModerationAreForbidden() {
        Registered seller = register("seller");
        Registered user = register("user");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");
        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");
        UUID own = fixedPriceListing(moderator.id(), "ACTIVE");

        for (String path : new String[] {"/api/v1/moderation/reports", "/api/v1/moderation/actions",
                "/api/v1/moderation/reports?id=" + UUID.randomUUID()}) {
            Response forbidden = get(path, user.token());
            assertThat(forbidden.status()).as(forbidden.body()).isEqualTo(403);
            assertThat(code(forbidden)).isEqualTo("MARKETPLACE_FORBIDDEN");
        }
        Response sellerHide = post("/api/v1/moderation/listings/" + listing + "/hide",
                Map.of("reasonCode", "SPAM"), seller.token());
        assertThat(sellerHide.status()).as(sellerHide.body()).isEqualTo(403);
        assertThat(code(sellerHide)).isEqualTo("MARKETPLACE_FORBIDDEN");

        Response self = post("/api/v1/moderation/listings/" + own + "/hide",
                Map.of("reasonCode", "SPAM"), moderator.token());
        assertThat(self.status()).as(self.body()).isEqualTo(403);
        assertThat(code(self)).isEqualTo("MARKETPLACE_SELF_MODERATION");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                own.toString())).isEqualTo("ACTIVE");
        assertThat(countActions("LISTING", own)).isZero();
        assertThat(countAudit("LISTING", own)).isZero();
        assertThat(get("/api/v1/moderation/reports", null).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("TEST-1005 / AC-114: suspension revokes sessions, hides listings and cancels auctions")
    void suspensionCascade() {
        Registered seller = register("seller");
        Registered bidder = register("bidder");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");
        UUID fixed = fixedPriceListing(seller.id(), "ACTIVE");
        UUID auction = auctionListing(seller.id(), "ACTIVE", "OPEN", Instant.now().minus(1, ChronoUnit.HOURS),
                Instant.now().plus(1, ChronoUnit.DAYS));
        placeBid(auction, bidder.id(), 5000L);

        Response suspended = post("/api/v1/moderation/users/" + seller.id() + "/suspend",
                Map.of("reasonCode", "FRAUD", "notes", "Repeated fraud"), moderator.token());
        assertThat(suspended.status()).as(suspended.body()).isEqualTo(200);
        assertThat(json(suspended).get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(json(suspended).get("userId").asText()).isEqualTo(seller.id().toString());

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                seller.id().toString())).isEqualTo("SUSPENDED");
        Long activeTokens = jdbc.queryForObject("""
                SELECT count(*) FROM refresh_token WHERE user_id = ?::uuid AND revoked_at IS NULL
                """, Long.class, seller.id().toString());
        assertThat(activeTokens).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                fixed.toString())).isEqualTo("SUSPENDED");
        assertThat(jdbc.queryForObject("SELECT status FROM auction WHERE listing_id = ?::uuid", String.class,
                auction.toString())).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM bid WHERE listing_id = ?::uuid", String.class,
                auction.toString())).isEqualTo("LOST");
        Map<String, Object> cancelledAuction = jdbc.queryForMap("""
                SELECT current_high_bid_id, bid_count FROM auction WHERE listing_id = ?::uuid
                """, auction.toString());
        assertThat(cancelledAuction.get("current_high_bid_id")).isNull();
        assertThat(((Number) cancelledAuction.get("bid_count")).intValue()).isZero();

        Response next = get("/api/v1/me", seller.token());
        assertThat(next.status()).as(next.body()).isEqualTo(403);
        assertThat(code(next)).isEqualTo("MARKETPLACE_ACCOUNT_SUSPENDED");

        assertThat(countActions("USER", seller.id())).isEqualTo(1);
        assertThat(countAudit("USER", seller.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-1006 / AC-115: each action writes one action row and one audit row that cannot change")
    void actionsAndAuditAreAppendOnly() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");
        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");
        UUID reportId = UUID.fromString(json(report(reporter.token(), listing, "FRAUD", null)).get("id").asText());

        String correlationId = UUID.randomUUID().toString();
        Response hidden = http.post("/api/v1/moderation/listings/" + listing + "/hide",
                json(Map.of("reasonCode", "FRAUD", "notes", "Fake brand")),
                Map.of("Authorization", "Bearer " + moderator.token(), "Content-Type", "application/json",
                        "X-Correlation-Id", correlationId));
        assertThat(hidden.status()).as(hidden.body()).isEqualTo(200);
        assertThat(countActions("LISTING", listing)).isEqualTo(1);
        assertThat(countAudit("LISTING", listing)).isEqualTo(1);
        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT action, target_type, reason_code, correlation_id, metadata::text AS metadata
                FROM audit_log WHERE target_type = 'LISTING' AND target_id = ?::uuid
                """, listing.toString());
        assertThat(audit.get("action")).isEqualTo("HIDE_LISTING");
        assertThat(audit.get("reason_code")).isEqualTo("FRAUD");
        assertThat(audit.get("correlation_id")).isEqualTo(correlationId);
        assertThat(audit.get("metadata").toString()).contains("reasonCode", "notes", "Fake brand");

        Response resolved = post("/api/v1/moderation/reports/" + reportId + "/resolve",
                Map.of("outcome", "ACTIONED", "notes", "Takedown applied"), moderator.token());
        assertThat(resolved.status()).as(resolved.body()).isEqualTo(200);
        assertThat(json(resolved).get("status").asText()).isEqualTo("ACTIONED");
        assertThat(json(resolved).get("resolutionOutcome").asText()).isEqualTo("ACTIONED");
        assertThat(countActions("REPORT", reportId)).isEqualTo(1);
        assertThat(countAudit("REPORT", reportId)).isEqualTo(1);
        Map<String, Object> action = jdbc.queryForMap("""
                SELECT action, target_type FROM moderation_action
                WHERE target_type = 'REPORT' AND target_id = ?::uuid
                """, reportId.toString());
        assertThat(action.get("action")).isEqualTo("RESOLVE_REPORT");
        assertThat(action.get("target_type")).isEqualTo("REPORT");
        assertThat(jdbc.queryForObject("""
                SELECT metadata::text FROM audit_log WHERE target_type = 'REPORT' AND target_id = ?::uuid
                """, String.class, reportId.toString())).contains("outcome", "ACTIONED", "notes");

        assertThatThrownBy(() -> jdbc.update("UPDATE moderation_action SET notes = 'changed'"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasRootCauseInstanceOf(SQLException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM moderation_action"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE audit_log SET action = 'changed'"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO moderation_action (moderator_id, target_type, target_id, action, reason_code)
                VALUES (?::uuid, 'LISTING', ?::uuid, 'RESOLVE_REPORT', 'FRAUD')
                """, moderator.id().toString(), listing.toString()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasMessageContaining("chk_moderation_report_target");
    }

    @Test
    @DisplayName("TEST-1007 / AC-116: restore honours SOLD/EXPIRED and unsuspend keeps sessions revoked")
    void restoreAndUnsuspend() {
        Registered seller = register("seller");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        UUID live = auctionListing(seller.id(), "ACTIVE", "OPEN", Instant.now().minus(1, ChronoUnit.HOURS),
                Instant.now().plus(1, ChronoUnit.DAYS));
        assertThat(post("/api/v1/moderation/listings/" + live + "/hide", Map.of("reasonCode", "SPAM"),
                moderator.token()).status()).isEqualTo(200);
        Response restored = post("/api/v1/moderation/listings/" + live + "/restore", Map.of(), moderator.token());
        assertThat(restored.status()).as(restored.body()).isEqualTo(200);
        assertThat(json(restored).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM auction WHERE listing_id = ?::uuid", String.class,
                live.toString())).isEqualTo("OPEN");

        UUID expired = auctionListing(seller.id(), "EXPIRED", "CLOSED_UNSOLD",
                Instant.now().minus(3, ChronoUnit.DAYS), Instant.now().minus(1, ChronoUnit.DAYS));
        jdbc.update("UPDATE listing SET expired_at = now() WHERE id = ?::uuid", expired.toString());
        assertThat(post("/api/v1/moderation/listings/" + expired + "/hide", Map.of("reasonCode", "SPAM"),
                moderator.token()).status()).isEqualTo(200);
        Response expiredRestore = post("/api/v1/moderation/listings/" + expired + "/restore", Map.of(),
                moderator.token());
        assertThat(json(expiredRestore).get("status").asText()).isEqualTo("EXPIRED");

        UUID sold = fixedPriceListing(seller.id(), "SOLD");
        assertThat(post("/api/v1/moderation/listings/" + sold + "/hide", Map.of("reasonCode", "SPAM"),
                moderator.token()).status()).isEqualTo(200);
        Response soldRestore = post("/api/v1/moderation/listings/" + sold + "/restore", Map.of(),
                moderator.token());
        assertThat(json(soldRestore).get("status").asText()).isEqualTo("SOLD");

        Response notSuspended = post("/api/v1/moderation/listings/" + sold + "/restore", Map.of(),
                moderator.token());
        assertThat(notSuspended.status()).as(notSuspended.body()).isEqualTo(409);

        UUID suspendable = fixedPriceListing(seller.id(), "ACTIVE");
        assertThat(post("/api/v1/moderation/users/" + seller.id() + "/suspend", Map.of("reasonCode", "FRAUD"),
                moderator.token()).status()).isEqualTo(200);
        Response unsuspended = post("/api/v1/moderation/users/" + seller.id() + "/unsuspend", Map.of(),
                moderator.token());
        assertThat(unsuspended.status()).as(unsuspended.body()).isEqualTo(200);
        assertThat(json(unsuspended).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                seller.id().toString())).isEqualTo("ACTIVE");
        Long activeTokens = jdbc.queryForObject("""
                SELECT count(*) FROM refresh_token WHERE user_id = ?::uuid AND revoked_at IS NULL
                """, Long.class, seller.id().toString());
        assertThat(activeTokens).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                suspendable.toString())).isEqualTo("SUSPENDED");
        assertThat(post("/api/v1/moderation/users/" + seller.id() + "/unsuspend", Map.of(),
                moderator.token()).status()).isEqualTo(409);
    }

    @Test
    @DisplayName("TEST-1009 / AC-118: moderation errors use stable codes and Retry-After for rate limits")
    void errorMapping() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        JsonNode missing = json(get("/api/v1/moderation/reports?id=" + UUID.randomUUID(),
                moderator.token()));
        assertThat(missing.get("totalElements").asLong()).isZero();
        Response unknownResolve = post("/api/v1/moderation/reports/" + UUID.randomUUID() + "/resolve",
                Map.of("outcome", "DISMISSED"), moderator.token());
        assertThat(unknownResolve.status()).as(unknownResolve.body()).isEqualTo(404);
        assertThat(code(unknownResolve)).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(post("/api/v1/moderation/listings/" + UUID.randomUUID() + "/hide",
                Map.of("reasonCode", "SPAM"), moderator.token()).status()).isEqualTo(404);
        assertThat(post("/api/v1/moderation/listings/" + UUID.randomUUID() + "/restore", Map.of(),
                moderator.token()).status()).isEqualTo(404);
        assertThat(post("/api/v1/moderation/users/" + UUID.randomUUID() + "/suspend",
                Map.of("reasonCode", "SPAM"), moderator.token()).status()).isEqualTo(404);
        assertThat(post("/api/v1/moderation/users/" + UUID.randomUUID() + "/unsuspend", Map.of(),
                moderator.token()).status()).isEqualTo(404);
        assertThat(get("/api/v1/moderation/reports?status=BOGUS", moderator.token()).status()).isEqualTo(400);
        assertThat(get("/api/v1/moderation/reports?page=-1", moderator.token()).status()).isEqualTo(400);
        assertThat(get("/api/v1/moderation/actions?targetType=BOGUS", moderator.token()).status())
                .isEqualTo(400);
        assertThat(get("/api/v1/moderation/actions?targetId=not-a-uuid", moderator.token()).status())
                .isEqualTo(400);

        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");
        assertThat(post("/api/v1/moderation/listings/" + listing + "/hide", Map.of(), moderator.token())
                .status()).isEqualTo(400);
        UUID reportId = UUID.fromString(json(report(reporter.token(), listing, "SPAM", null)).get("id").asText());
        assertThat(post("/api/v1/moderation/reports/" + reportId + "/resolve", Map.of("outcome", "BOGUS"),
                moderator.token()).status()).isEqualTo(400);
        assertThat(post("/api/v1/moderation/reports/" + reportId + "/resolve", Map.of("outcome", "DISMISSED"),
                moderator.token()).status()).isEqualTo(200);
        Response twice = post("/api/v1/moderation/reports/" + reportId + "/resolve",
                Map.of("outcome", "ACTIONED"), moderator.token());
        assertThat(twice.status()).as(twice.body()).isEqualTo(409);
        assertThat(code(twice)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");

        Registered limited = register("limited");
        for (int i = 0; i < 3; i++) {
            UUID target = fixedPriceListing(seller.id(), "ACTIVE");
            assertThat(report(limited.token(), target, "SPAM", null).status()).isEqualTo(201);
        }
        Response throttled = report(limited.token(), fixedPriceListing(seller.id(), "ACTIVE"), "SPAM", null);
        assertThat(throttled.status()).as(throttled.body()).isEqualTo(429);
        assertThat(code(throttled)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(throttled.header("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("TEST-1010 / AC-163: the queue is oldest first and resolution outcomes are final")
    void queueOrderAndResolution() {
        Registered seller = register("seller");
        Registered first = register("first");
        Registered second = register("second");
        Registered third = register("third");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        UUID listingA = fixedPriceListing(seller.id(), "ACTIVE");
        UUID listingB = fixedPriceListing(seller.id(), "ACTIVE");
        UUID listingC = fixedPriceListing(seller.id(), "ACTIVE");
        UUID reportA = UUID.fromString(json(report(first.token(), listingA, "SPAM", null)).get("id").asText());
        UUID reportB = UUID.fromString(json(report(second.token(), listingB, "FRAUD", null)).get("id").asText());
        UUID reportC = UUID.fromString(json(report(third.token(), listingC, "OFFENSIVE", null)).get("id").asText());
        jdbc.update("UPDATE report SET created_at = now() - interval '3 hours' WHERE id = ?::uuid",
                reportA.toString());
        jdbc.update("UPDATE report SET created_at = now() - interval '2 hours' WHERE id = ?::uuid",
                reportB.toString());
        jdbc.update("UPDATE report SET created_at = now() - interval '1 hour' WHERE id = ?::uuid",
                reportC.toString());

        Response page = get("/api/v1/moderation/reports?status=OPEN&page=0&size=2", moderator.token());
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        JsonNode body = json(page);
        assertThat(body.get("totalElements").asLong()).isEqualTo(3);
        assertThat(body.get("totalPages").asInt()).isEqualTo(2);
        assertThat(body.get("content").get(0).get("id").asText()).isEqualTo(reportA.toString());
        assertThat(body.get("content").get(1).get("id").asText()).isEqualTo(reportB.toString());
        JsonNode secondPage = json(get("/api/v1/moderation/reports?status=OPEN&page=1&size=2",
                moderator.token()));
        assertThat(secondPage.get("content").get(0).get("id").asText()).isEqualTo(reportC.toString());
        assertThat(body.get("content").get(0).get("listingTitle").asText()).isNotBlank();
        assertThat(body.get("content").get(0).get("reporterDisplayName").asText()).isNotBlank();

        JsonNode detail = json(get("/api/v1/moderation/reports?id=" + reportA, moderator.token()))
                .get("content").get(0);
        assertThat(detail.get("id").asText()).isEqualTo(reportA.toString());
        assertThat(detail.get("status").asText()).isEqualTo("OPEN");
        assertThat(detail.get("sellerId").asText()).isEqualTo(seller.id().toString());

        Response actioned = post("/api/v1/moderation/reports/" + reportA + "/resolve",
                Map.of("outcome", "ACTIONED", "notes", "Removed"), moderator.token());
        assertThat(actioned.status()).as(actioned.body()).isEqualTo(200);
        Response dismissed = post("/api/v1/moderation/reports/" + reportB + "/resolve",
                Map.of("outcome", "DISMISSED", "notes", "Not a violation"), moderator.token());
        assertThat(dismissed.status()).as(dismissed.body()).isEqualTo(200);
        assertThat(json(dismissed).get("status").asText()).isEqualTo("DISMISSED");

        JsonNode queue = json(get("/api/v1/moderation/reports?status=OPEN", moderator.token()));
        assertThat(queue.get("totalElements").asLong()).isEqualTo(1);
        assertThat(queue.get("content").get(0).get("id").asText()).isEqualTo(reportC.toString());
        assertThat(json(get("/api/v1/moderation/reports?status=ACTIONED", moderator.token()))
                .get("totalElements").asLong()).isEqualTo(1);
        assertThat(json(get("/api/v1/moderation/reports?status=DISMISSED", moderator.token()))
                .get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-1012 / AC-190: history is newest first, filterable and free of personal data")
    void historyFiltersAndNoPersonalData() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        Registered moderator = register("moderator");
        Registered admin = register("admin");
        grantRole(moderator.id(), "MODERATOR");
        grantRole(admin.id(), "ADMIN");

        UUID listingA = fixedPriceListing(seller.id(), "ACTIVE");
        UUID listingB = fixedPriceListing(seller.id(), "ACTIVE");
        UUID reportId = UUID.fromString(json(report(reporter.token(), listingA, "FRAUD", null)).get("id").asText());
        assertThat(post("/api/v1/moderation/listings/" + listingA + "/hide", Map.of("reasonCode", "FRAUD"),
                moderator.token()).status()).isEqualTo(200);
        assertThat(post("/api/v1/moderation/listings/" + listingB + "/hide", Map.of("reasonCode", "SPAM"),
                moderator.token()).status()).isEqualTo(200);
        assertThat(post("/api/v1/moderation/reports/" + reportId + "/resolve", Map.of("outcome", "ACTIONED"),
                moderator.token()).status()).isEqualTo(200);

        Response history = get("/api/v1/moderation/actions?page=0&size=2", moderator.token());
        assertThat(history.status()).as(history.body()).isEqualTo(200);
        JsonNode body = json(history);
        assertThat(body.get("totalElements").asLong()).isEqualTo(3);
        assertThat(body.get("totalPages").asInt()).isEqualTo(2);
        assertThat(body.get("content").get(0).get("action").asText()).isEqualTo("RESOLVE_REPORT");
        assertThat(body.get("content").get(1).get("action").asText()).isEqualTo("HIDE_LISTING");
        assertThat(body.get("content").get(0).get("actorDisplayName").asText()).isNotBlank();

        JsonNode listingFilter = json(get("/api/v1/moderation/actions?targetType=LISTING&targetId=" + listingA,
                admin.token()));
        assertThat(listingFilter.get("totalElements").asLong()).isEqualTo(1);
        assertThat(listingFilter.get("content").get(0).get("targetId").asText()).isEqualTo(listingA.toString());
        JsonNode reportFilter = json(get("/api/v1/moderation/actions?targetType=REPORT", admin.token()));
        assertThat(reportFilter.get("totalElements").asLong()).isEqualTo(1);

        for (Response response : new Response[] {history, get("/api/v1/moderation/actions", moderator.token())}) {
            assertThat(response.body()).doesNotContain("\"email\"", "\"phone\"", "@example.test", PHONE);
            assertThat(response.body()).doesNotContain(seller.email(), reporter.email());
        }
        assertThat(get("/api/v1/moderation/actions", reporter.token()).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("TEST-1013 / AC-204: only an admin may suspend a moderator and admins are never targets")
    void privilegedTargetRules() {
        Registered moderator = register("moderator");
        Registered otherModerator = register("other-moderator");
        Registered admin = register("admin");
        grantRole(moderator.id(), "MODERATOR");
        grantRole(otherModerator.id(), "MODERATOR");
        grantRole(admin.id(), "ADMIN");

        Response adminTarget = post("/api/v1/moderation/users/" + admin.id() + "/suspend",
                Map.of("reasonCode", "FRAUD"), moderator.token());
        assertThat(adminTarget.status()).as(adminTarget.body()).isEqualTo(403);
        assertThat(code(adminTarget)).isEqualTo("MARKETPLACE_FORBIDDEN_TARGET");
        assertThat(countActions("USER", admin.id())).isZero();
        assertThat(countAudit("USER", admin.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                admin.id().toString())).isEqualTo("ACTIVE");

        Response moderatorTarget = post("/api/v1/moderation/users/" + otherModerator.id() + "/suspend",
                Map.of("reasonCode", "FRAUD"), moderator.token());
        assertThat(moderatorTarget.status()).as(moderatorTarget.body()).isEqualTo(403);
        assertThat(code(moderatorTarget)).isEqualTo("MARKETPLACE_FORBIDDEN_TARGET");
        assertThat(countActions("USER", otherModerator.id())).isZero();
        assertThat(countAudit("USER", otherModerator.id())).isZero();

        Response byAdmin = post("/api/v1/moderation/users/" + otherModerator.id() + "/suspend",
                Map.of("reasonCode", "FRAUD"), admin.token());
        assertThat(byAdmin.status()).as(byAdmin.body()).isEqualTo(200);
        assertThat(json(byAdmin).get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(countActions("USER", otherModerator.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-1014 / AC-221: a moderator cannot suspend their own account")
    void selfSuspensionIsForbidden() {
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        Response self = post("/api/v1/moderation/users/" + moderator.id() + "/suspend",
                Map.of("reasonCode", "FRAUD"), moderator.token());
        assertThat(self.status()).as(self.body()).isEqualTo(403);
        assertThat(code(self)).isEqualTo("MARKETPLACE_FORBIDDEN_TARGET");
        assertThat(countActions("USER", moderator.id())).isZero();
        assertThat(countAudit("USER", moderator.id())).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                moderator.id().toString())).isEqualTo("ACTIVE");
        assertThat(get("/api/v1/moderation/reports", moderator.token()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("TEST-1015 / AC-222: conflict of interest blocks self-moderation and another moderator may act")
    void conflictOfInterest() {
        Registered seller = register("seller");
        Registered reporter = register("reporter");
        Registered moderator = register("moderator");
        Registered ownerModerator = register("owner-moderator");
        Registered other = register("other-moderator");
        grantRole(moderator.id(), "MODERATOR");
        grantRole(ownerModerator.id(), "MODERATOR");
        grantRole(other.id(), "MODERATOR");

        UUID listing = fixedPriceListing(seller.id(), "ACTIVE");
        UUID ownReport = UUID.fromString(json(report(moderator.token(), listing, "SPAM", null)).get("id").asText());
        Response ownResolution = post("/api/v1/moderation/reports/" + ownReport + "/resolve",
                Map.of("outcome", "DISMISSED"), moderator.token());
        assertThat(ownResolution.status()).as(ownResolution.body()).isEqualTo(403);
        assertThat(code(ownResolution)).isEqualTo("MARKETPLACE_SELF_MODERATION");
        assertThat(jdbc.queryForObject("SELECT status FROM report WHERE id = ?::uuid", String.class,
                ownReport.toString())).isEqualTo("OPEN");
        assertThat(countActions("REPORT", ownReport)).isZero();
        assertThat(countAudit("REPORT", ownReport)).isZero();

        UUID ownedListing = fixedPriceListing(ownerModerator.id(), "ACTIVE");
        UUID listingReport = UUID.fromString(json(report(reporter.token(), ownedListing, "FRAUD", null))
                .get("id").asText());
        Response ownHide = post("/api/v1/moderation/listings/" + ownedListing + "/hide",
                Map.of("reasonCode", "FRAUD"), ownerModerator.token());
        assertThat(ownHide.status()).as(ownHide.body()).isEqualTo(403);
        assertThat(code(ownHide)).isEqualTo("MARKETPLACE_SELF_MODERATION");
        Response ownListingResolution = post("/api/v1/moderation/reports/" + listingReport + "/resolve",
                Map.of("outcome", "ACTIONED"), ownerModerator.token());
        assertThat(ownListingResolution.status()).as(ownListingResolution.body()).isEqualTo(403);
        assertThat(code(ownListingResolution)).isEqualTo("MARKETPLACE_SELF_MODERATION");
        assertThat(countActions("LISTING", ownedListing)).isZero();
        assertThat(countAudit("LISTING", ownedListing)).isZero();

        assertThat(post("/api/v1/moderation/reports/" + ownReport + "/resolve",
                Map.of("outcome", "DISMISSED"), other.token()).status()).isEqualTo(200);
        assertThat(post("/api/v1/moderation/listings/" + ownedListing + "/hide",
                Map.of("reasonCode", "FRAUD"), other.token()).status()).isEqualTo(200);
    }

    private Response report(String token, UUID listingId, String reasonCode, String details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("listingId", listingId);
        body.put("reasonCode", reasonCode);
        body.put("details", details);
        return post("/api/v1/reports", body, token);
    }

    private Response bid(String token, UUID listingId, long amountMinor) {
        return http.post("/api/v1/listings/" + listingId + "/bids",
                json(Map.of("amount", Map.of("amountMinor", amountMinor, "currency", "EUR"))),
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Idempotency-Key", UUID.randomUUID().toString()));
    }

    private void placeBid(UUID listingId, UUID bidderId, long amountMinor) {
        jdbc.update("""
                INSERT INTO bid (id, listing_id, bidder_id, amount_minor, status, placed_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, 'ACTIVE', now())
                """, UUID.randomUUID().toString(), listingId.toString(), bidderId.toString(), amountMinor);
    }

    private UUID fixedPriceListing(UUID sellerId, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, suspended_reason_code, published_at, sold_at, expired_at,
                    created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'FIXED_PRICE', ?, 2500, ?, now(), ?, ?, now(),
                    now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Moderation listing " + id.toString().substring(0, 8),
                "A listing used by the moderation integration tests.", status,
                "SUSPENDED".equals(status) ? "OTHER" : null,
                timestamp("SOLD".equals(status) ? Instant.now() : null),
                timestamp("EXPIRED".equals(status) ? Instant.now() : null));
        return id;
    }

    private UUID auctionListing(UUID sellerId, String listingStatus, String auctionStatus, Instant startsAt,
            Instant endsAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, suspended_reason_code, published_at, sold_at, expired_at,
                    created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'AUCTION', ?, NULL, ?, now(), ?, ?, now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Auction listing " + id.toString().substring(0, 8),
                "An auction used by the moderation integration tests.", listingStatus,
                "SUSPENDED".equals(listingStatus) ? "OTHER" : null,
                timestamp("SOLD".equals(listingStatus) ? Instant.now() : null),
                timestamp("EXPIRED".equals(listingStatus) ? Instant.now() : null));
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at, status)
                VALUES (?::uuid, 1000, 100, ?, ?, ?)
                """, id.toString(), timestamp(startsAt), timestamp(endsAt), auctionStatus);
        return id;
    }

    private void enableContactSharing(Registered user) {
        Response response = http.exchange("PATCH", "/api/v1/me",
                Map.of("Authorization", "Bearer " + user.token(), "Content-Type", "application/json"),
                json(Map.of("contactSharingEnabled", true)));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    private void grantRole(UUID userId, String role) {
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?::uuid, ?) ON CONFLICT DO NOTHING",
                userId.toString(), role);
    }

    private Registered register(String prefix) {
        String email = prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", "Test " + prefix);
        body.put("phone", PHONE);
        body.put("city", "Berlin");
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

    private Response get(String path, String token) {
        return token == null ? http.get(path, Map.of()) : http.get(path, bearer(token));
    }

    private Response post(String path, Object body, String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (token != null) {
            headers.put("Authorization", "Bearer " + token);
        }
        headers.put("Content-Type", "application/json");
        return http.post(path, json(body), headers);
    }

    private long countReports(UUID listingId) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM report WHERE listing_id = ?::uuid", Long.class,
                listingId.toString());
        return count == null ? 0 : count;
    }

    private long countActions(String targetType, UUID targetId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM moderation_action WHERE target_type = ? AND target_id = ?::uuid
                """, Long.class, targetType, targetId.toString());
        return count == null ? 0 : count;
    }

    private long countAudit(String targetType, UUID targetId) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM audit_log WHERE target_type = ? AND target_id = ?::uuid
                """, Long.class, targetType, targetId.toString());
        return count == null ? 0 : count;
    }

    private long count(String table) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
        return count == null ? 0 : count;
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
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

    private static Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    private record Registered(UUID id, String email, String token) {
    }
}
