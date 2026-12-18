package com.marketplace.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.privacy.application.RequestErasure;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.BinaryResponse;
import com.marketplace.support.HttpTestClient.Response;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-013")
@Tag("regression")
@DisplayName("FEAT-013: GDPR privacy lifecycle")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.privacy.anonymization-initial-delay-ms=86400000",
        "marketplace.privacy.retention-initial-delay-ms=86400000"
})
class Feature013IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final String PHONE = "+4915112345678";
    private static final String TERMS_VERSION = "2026-01-01";
    private static final String PRIVACY_VERSION = "2026-01-01";
    private static final String TOMBSTONE = "00000000-0000-0000-0000-000000000000";
    private static final Path MEDIA_ROOT = createMediaRoot();
    private static final byte[] PNG = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.marketplace.privacy.infrastructure.PrivacyScheduler privacyScheduler;

    @Autowired
    private RequestErasure requestErasure;

    private HttpTestClient http;
    private UUID category;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        registry.add("marketplace.media.root", MEDIA_ROOT::toString);
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE app_user CASCADE");
        jdbc.execute("TRUNCATE TABLE idempotency_key, scheduled_job_run, metric_daily");
        jdbc.update("""
                INSERT INTO app_user (id, email, display_name, status, anonymized_at)
                VALUES (?::uuid, 'deleted+system-idempotency@invalid', 'Deleted user', 'DELETED', now())
                """, TOMBSTONE);
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("AC-140, AC-229: export is an owner-only ZIP with data.json and no other user's data")
    void export_zipContainsOnlyOwnDataAndIsAudited() throws IOException {
        Registered owner = register("owner", true);
        Registered other = register("other", false);
        UUID ownerListing = listing(owner.id(), "ACTIVE", "FIXED_PRICE", "Owner bicycle for sale");
        UUID otherListing = listing(other.id(), "ACTIVE", "FIXED_PRICE", "Other private scooter");
        UUID ownerComment = comment(ownerListing, owner.id(), "Owner public comment body");
        comment(otherListing, other.id(), "Other secret comment body");
        UUID ownerReport = report(otherListing, owner.id(), "Owner report details");

        Response created = post("/api/v1/me/privacy/exports", Map.of(), owner.token());
        assertThat(created.status()).as(created.body()).isEqualTo(202);
        JsonNode request = json(created);
        UUID requestId = UUID.fromString(request.get("requestId").asText());
        assertThat(request.get("status").asText()).isEqualTo("REQUESTED");

        String archivePath = jdbc.queryForObject(
                "SELECT archive_path FROM privacy_request WHERE id = ?::uuid", String.class,
                requestId.toString());
        assertThat(archivePath).isNotBlank();
        assertThat(archivePath).startsWith("privacy/exports/" + owner.id() + "/");
        Long archiveLifetime = jdbc.queryForObject("""
                SELECT extract(epoch FROM (archive_expires_at - requested_at))::bigint
                  FROM privacy_request WHERE id = ?::uuid
                """, Long.class, requestId.toString());
        assertThat(archiveLifetime).isEqualTo(Duration.ofHours(24).toSeconds());

        JsonNode list = json(get("/api/v1/me/privacy/requests", owner.token()));
        assertThat(list.isArray()).isTrue();
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).get("requestId").asText()).isEqualTo(requestId.toString());
        assertThat(list.get(0).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(list.get(0).get("downloadAvailable").asBoolean()).isTrue();
        assertThat(list.get(0).propertyNames()).doesNotContain("archivePath", "archive_path");

        BinaryResponse download = http.getBytes(
                "/api/v1/me/privacy/exports/" + requestId + "/download", bearer(owner.token()));
        assertThat(download.status()).isEqualTo(200);
        assertThat(download.header("Content-Type")).contains("application/zip");
        assertThat(download.header("Content-Disposition")).contains("attachment");
        assertThat(download.header("Cache-Control")).contains("no-store");
        assertThat(download.body().length).isGreaterThan(0);

        Map<String, byte[]> entries = unzip(download.body());
        assertThat(entries.keySet()).containsExactly("data.json");
        String dataText = new String(entries.get("data.json"), StandardCharsets.UTF_8);
        JsonNode data = objectMapper.readTree(dataText);
        assertThat(data.get("profile").get("email").asText()).isEqualTo(owner.email());
        assertThat(data.get("profile").get("contact_sharing_enabled").asBoolean()).isFalse();
        assertThat(types(data.get("consents"))).contains("TERMS", "PRIVACY", "MARKETING");
        assertThat(ids(data.get("listings"))).containsExactly(ownerListing.toString());
        assertThat(ids(data.get("comments"))).containsExactly(ownerComment.toString());
        assertThat(ids(data.get("reports"))).containsExactly(ownerReport.toString());
        assertThat(data.get("auditEntries").isArray()).isTrue();

        String passwordHash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?::uuid",
                String.class, owner.id().toString());
        assertThat(dataText).doesNotContain(other.email(), "Other secret comment body", passwordHash,
                "password_hash", "passwordHash", "refresh_token");
        assertThat(count("SELECT count(*) FROM audit_log WHERE actor_id = ?::uuid AND action = ?",
                owner.id().toString(), "PRIVACY_EXPORT_REQUESTED")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_log WHERE actor_id = ?::uuid AND action = ?",
                owner.id().toString(), "PRIVACY_EXPORT_COMPLETED")).isEqualTo(1);

        assertThat(http.get("/api/v1/me/privacy/exports/" + requestId + "/download",
                bearer(other.token())).status()).isEqualTo(404);
        assertThat(http.get("/api/v1/me/privacy/exports/" + UUID.randomUUID() + "/download",
                bearer(owner.token())).status()).isEqualTo(404);
        assertThat(http.get("/api/v1/me/privacy/exports/" + requestId + "/download", Map.of()).status())
                .isEqualTo(401);
    }

    @Test
    @DisplayName("AC-141, AC-149: second export in 24h is throttled and an expired link returns 410")
    void export_isThrottledAndExpiredLinkReturnsGone() {
        Registered user = register("throttle", false);

        Response first = post("/api/v1/me/privacy/exports", Map.of(), user.token());
        assertThat(first.status()).as(first.body()).isEqualTo(202);

        Response throttled = post("/api/v1/me/privacy/exports", Map.of(), user.token());
        assertThat(throttled.status()).isEqualTo(429);
        assertThat(code(throttled)).isEqualTo("MARKETPLACE_EXPORT_THROTTLED");
        assertThat(throttled.header("Retry-After")).isNotBlank();
        assertThat(count("SELECT count(*) FROM privacy_request WHERE user_id = ?::uuid AND type = 'EXPORT'",
                user.id().toString())).isEqualTo(1);

        jdbc.update("""
                UPDATE privacy_request
                   SET requested_at = now() - interval '25 hours', completed_at = now() - interval '25 hours',
                       archive_expires_at = now() - interval '1 hour'
                 WHERE user_id = ?::uuid AND type = 'EXPORT'
                """, user.id().toString());
        Response second = post("/api/v1/me/privacy/exports", Map.of(), user.token());
        assertThat(second.status()).as(second.body()).isEqualTo(202);
        UUID secondId = UUID.fromString(json(second).get("requestId").asText());

        jdbc.update("UPDATE privacy_request SET archive_expires_at = now() - interval '1 hour' "
                + "WHERE id = ?::uuid", secondId.toString());
        Response expired = http.get("/api/v1/me/privacy/exports/" + secondId + "/download",
                bearer(user.token()));
        assertThat(expired.status()).isEqualTo(410);
        assertThat(code(expired)).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(expired.body()).containsIgnoringCase("expired").doesNotContain("data.json", "listings");
    }

    @Test
    @DisplayName("AC-142, AC-143, AC-193: erasure enters grace, restricts access and can be cancelled")
    void erasure_entersGraceRestrictsAccessAndCancels() {
        Registered user = register("grace", false);
        assertThat(activeRefreshTokens(user.id())).isEqualTo(1);

        Response requested = post("/api/v1/me/privacy/erasure", Map.of(), user.token());
        assertThat(requested.status()).as(requested.body()).isEqualTo(202);
        JsonNode body = json(requested);
        assertThat(body.get("status").asText()).isEqualTo("REQUESTED");
        Instant grace = Instant.parse(body.get("graceEndsAt").asText());
        assertThat(grace).isBetween(Instant.now().plus(Duration.ofDays(29)),
                Instant.now().plus(Duration.ofDays(31)));
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                user.id().toString())).isEqualTo("PENDING_DELETION");
        assertThat(jdbc.queryForObject("SELECT status FROM privacy_request WHERE user_id = ?::uuid "
                + "AND type = 'ERASURE'", String.class, user.id().toString())).isEqualTo("REQUESTED");
        assertThat(activeRefreshTokens(user.id())).isZero();

        var conflictResult = requestErasure.execute(new CurrentUser(user.id(), user.email(), "Grace User",
                List.of("USER"), AccountStatus.PENDING_DELETION), null);
        assertThat(conflictResult.isOk()).isFalse();
        assertThat(conflictResult.failure().orElseThrow().code())
                .isEqualTo(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION);

        assertThat(jdbc.queryForObject("SELECT session_invalid_before IS NULL FROM app_user "
                + "WHERE id = ?::uuid", Boolean.class, user.id().toString())).isTrue();

        Response blocked = get("/api/v1/me", user.token());
        assertThat(blocked.status()).isEqualTo(403);
        assertThat(code(blocked)).isEqualTo("MARKETPLACE_ACCOUNT_PENDING_DELETION");
        assertThat(get("/api/v1/me/privacy/requests", user.token()).status()).isEqualTo(403);

        Response relogin = login(user.email());
        assertThat(relogin.status()).as(relogin.body()).isEqualTo(200);
        assertThat(json(relogin).get("privacy").get("status").asText()).isEqualTo("REQUESTED");
        assertThat(json(relogin).get("privacy").get("graceEndsAt").isNull()).isFalse();
        String restrictedToken = json(relogin).get("accessToken").asText();
        Response restrictedMe = get("/api/v1/me", restrictedToken);
        assertThat(restrictedMe.status()).isEqualTo(403);
        assertThat(code(restrictedMe)).isEqualTo("MARKETPLACE_ACCOUNT_PENDING_DELETION");
        Response conflict = post("/api/v1/me/privacy/erasure", Map.of(), restrictedToken);
        assertThat(conflict.status()).isEqualTo(403);
        assertThat(code(conflict)).isEqualTo("MARKETPLACE_ACCOUNT_PENDING_DELETION");

        Response cancelled = http.post("/api/v1/me/privacy/erasure/cancel", "{}", bearer(restrictedToken));
        assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);
        assertThat(json(cancelled).get("status").asText()).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                user.id().toString())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM privacy_request WHERE user_id = ?::uuid "
                + "AND type = 'ERASURE'", String.class, user.id().toString())).isEqualTo("CANCELLED");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'ERASURE_CANCELLED' "
                + "AND actor_id = ?::uuid", user.id().toString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT session_invalid_before IS NOT NULL FROM app_user "
                + "WHERE id = ?::uuid", Boolean.class, user.id().toString())).isTrue();
        assertThat(get("/api/v1/me", restrictedToken).status()).isEqualTo(401);
        assertThat(get("/api/v1/me", user.token()).status()).isEqualTo(401);

        Response activeLogin = login(user.email());
        assertThat(activeLogin.status()).as(activeLogin.body()).isEqualTo(200);
        String activeToken = json(activeLogin).get("accessToken").asText();
        Response noRequest = http.post("/api/v1/me/privacy/erasure/cancel", "{}", bearer(activeToken));
        assertThat(noRequest.status()).isEqualTo(404);
        assertThat(code(noRequest)).isEqualTo("MARKETPLACE_NOT_FOUND");

        Response mismatch = post("/api/v1/me/privacy/erasure",
                Map.of("userId", UUID.randomUUID()), activeToken);
        assertThat(mismatch.status()).isEqualTo(403);
        assertThat(code(mismatch)).isEqualTo("MARKETPLACE_FORBIDDEN");

        assertThat(post("/api/v1/me/privacy/erasure", Map.of(), activeToken).status()).isEqualTo(202);
        Response graceLogin = login(user.email());
        assertThat(graceLogin.status()).as(graceLogin.body()).isEqualTo(200);
        String graceToken = json(graceLogin).get("accessToken").asText();
        backdateGrace(user.id());
        Response lateCancel = http.post("/api/v1/me/privacy/erasure/cancel", "{}", bearer(graceToken));
        assertThat(lateCancel.status()).isEqualTo(409);
        assertThat(code(lateCancel)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
    }

    @Test
    @DisplayName("AC-143: cancellation invalidates pre-cancel access and refresh tokens; a fresh login works")
    void cancellationInvalidatesPreCancelSessions() {
        Registered user = register("session", false);
        Response requested = post("/api/v1/me/privacy/erasure", Map.of(), user.token());
        assertThat(requested.status()).as(requested.body()).isEqualTo(202);
        Response pendingOldToken = get("/api/v1/me", user.token());
        assertThat(pendingOldToken.status()).isEqualTo(403);
        assertThat(code(pendingOldToken)).isEqualTo("MARKETPLACE_ACCOUNT_PENDING_DELETION");

        Response graceLogin = login(user.email());
        assertThat(graceLogin.status()).as(graceLogin.body()).isEqualTo(200);
        String graceToken = json(graceLogin).get("accessToken").asText();
        String graceCookie = cookie(graceLogin);

        Response cancelled = http.post("/api/v1/me/privacy/erasure/cancel", "{}", bearer(graceToken));
        assertThat(cancelled.status()).as(cancelled.body()).isEqualTo(200);

        Response staleAccess = get("/api/v1/me", user.token());
        assertThat(staleAccess.status()).isEqualTo(401);
        assertThat(code(staleAccess)).isEqualTo("MARKETPLACE_UNAUTHENTICATED");
        Response staleGraceAccess = get("/api/v1/me", graceToken);
        assertThat(staleGraceAccess.status()).isEqualTo(401);
        assertThat(code(staleGraceAccess)).isEqualTo("MARKETPLACE_UNAUTHENTICATED");

        Response staleRefresh = http.post("/api/v1/auth/refresh", "",
                Map.of("Cookie", graceCookie));
        assertThat(staleRefresh.status()).isEqualTo(401);
        assertThat(code(staleRefresh)).isEqualTo("MARKETPLACE_INVALID_REFRESH_TOKEN");

        Response freshLogin = login(user.email());
        assertThat(freshLogin.status()).as(freshLogin.body()).isEqualTo(200);
        String freshToken = json(freshLogin).get("accessToken").asText();
        assertThat(get("/api/v1/me", freshToken).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-144, AC-139, AC-194, AC-227: anonymization removes PII and keeps pseudonymous records")
    void anonymization_removesPersonalDataKeepsPseudonymousRecords() throws IOException {
        Registered seller = register("seller", false);
        Registered buyer = register("buyer", false);
        UUID sellerListing = listing(seller.id(), "ACTIVE", "FIXED_PRICE", "Seller archived item");
        UUID buyerListing = listing(buyer.id(), "ACTIVE", "FIXED_PRICE", "Buyer public item");
        UUID media = media(seller.id(), sellerListing);
        String mediaPath = jdbc.queryForObject("SELECT storage_path FROM media_upload WHERE id = ?::uuid",
                String.class, media.toString());
        UUID sellerComment = comment(buyerListing, seller.id(), "Seller comment that must hide");
        UUID buyerComment = comment(buyerListing, buyer.id(), "Buyer comment stays public");
        UUID thread = thread(buyerListing, buyer.id(), seller.id());
        UUID sellerMessage = message(thread, seller.id(), "Seller inquiry body stays stored");
        UUID buyerMessage = message(thread, buyer.id(), "Buyer inquiry body stays public");
        UUID completedOrder = order(buyerListing, seller.id(), buyer.id(), "COMPLETED");
        rating(completedOrder, buyerListing, seller.id(), 5);

        Response export = post("/api/v1/me/privacy/exports", Map.of(), seller.token());
        UUID exportId = UUID.fromString(json(export).get("requestId").asText());
        BinaryResponse archive = http.getBytes(
                "/api/v1/me/privacy/exports/" + exportId + "/download", bearer(seller.token()));
        assertThat(archive.status()).isEqualTo(200);
        JsonNode data = objectMapper.readTree(unzip(archive.body()).get("data.json"));
        assertThat(ids(data.get("comments"))).containsExactly(sellerComment.toString());
        assertThat(data.get("ratings").size()).isEqualTo(1);
        assertThat(data.get("listings").size()).isEqualTo(1);

        Response erasure = post("/api/v1/me/privacy/erasure", Map.of(), seller.token());
        assertThat(erasure.status()).as(erasure.body()).isEqualTo(202);
        backdateGrace(seller.id());
        privacyScheduler.anonymize();

        Map<String, Object> account = jdbc.queryForMap("SELECT * FROM app_user WHERE id = ?::uuid",
                seller.id().toString());
        assertThat(account.get("status")).isEqualTo("DELETED");
        assertThat(String.valueOf(account.get("email")))
                .isEqualTo(com.marketplace.privacy.domain.AnonymizationPlan.emailFor(seller.id()));
        assertThat(account.get("display_name")).isEqualTo("Deleted user");
        assertThat(account.get("phone_e164")).isNull();
        assertThat(account.get("city")).isNull();
        assertThat(account.get("password_hash")).isNull();
        assertThat(account.get("contact_sharing_enabled")).isEqualTo(false);
        assertThat(account.get("anonymized_at")).isNotNull();
        assertThat(count("SELECT count(*) FROM user_role WHERE user_id = ?::uuid", seller.id().toString()))
                .isZero();
        assertThat(count("SELECT count(*) FROM refresh_token WHERE user_id = ?::uuid", seller.id().toString()))
                .isZero();
        assertThat(count("SELECT count(*) FROM password_reset_token WHERE user_id = ?::uuid",
                seller.id().toString())).isZero();

        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                sellerListing.toString())).isEqualTo("ARCHIVED");
        assertThat(jdbc.queryForObject("SELECT status FROM listing WHERE id = ?::uuid", String.class,
                buyerListing.toString())).isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM listing_image WHERE listing_id = ?::uuid",
                sellerListing.toString())).isZero();
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", media.toString())).isZero();
        assertThat(Files.exists(MEDIA_ROOT.resolve(mediaPath))).isFalse();

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM listing_comment WHERE id = ?::uuid",
                java.sql.Timestamp.class, sellerComment.toString())).isNotNull();
        assertThat(jdbc.queryForObject("SELECT body FROM listing_comment WHERE id = ?::uuid", String.class,
                sellerComment.toString())).isEqualTo("Seller comment that must hide");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM listing_comment WHERE id = ?::uuid",
                java.sql.Timestamp.class, buyerComment.toString())).isNull();
        JsonNode publicComments = json(http.get("/api/v1/catalog/listings/" + buyerListing + "/comments"));
        assertThat(publicComments.get("totalElements").asLong()).isEqualTo(1);
        assertThat(publicComments.get("content").get(0).get("id").asText())
                .isEqualTo(buyerComment.toString());

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM inquiry_message WHERE id = ?::uuid",
                java.sql.Timestamp.class, sellerMessage.toString())).isNotNull();
        assertThat(jdbc.queryForObject("SELECT body FROM inquiry_message WHERE id = ?::uuid", String.class,
                sellerMessage.toString())).isEqualTo("Seller inquiry body stays stored");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM inquiry_message WHERE id = ?::uuid",
                java.sql.Timestamp.class, buyerMessage.toString())).isNull();
        assertThat(count("SELECT count(*) FROM inquiry_message WHERE thread_id = ?::uuid "
                + "AND deleted_at IS NULL", thread.toString())).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT buyer_id::text FROM order_rating WHERE order_id = ?::uuid",
                String.class, completedOrder.toString())).isEqualTo(seller.id().toString());
        assertThat(jdbc.queryForObject("SELECT buyer_id::text FROM marketplace_order WHERE id = ?::uuid",
                String.class, completedOrder.toString())).isEqualTo(seller.id().toString());
        assertThat(jdbc.queryForObject("SELECT status FROM privacy_request WHERE user_id = ?::uuid "
                + "AND type = 'ERASURE'", String.class, seller.id().toString())).isEqualTo("COMPLETED");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'PRIVACY_ERASURE_COMPLETED' "
                + "AND target_id = ?::uuid", seller.id().toString())).isEqualTo(1);

        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                seller.id().toString())).isEqualTo("DELETED");
        List<Map<String, Object>> runs = jdbc.queryForList("SELECT claimed_count, status FROM scheduled_job_run "
                + "WHERE job_name = 'privacy-anonymization' ORDER BY id");
        assertThat(runs).hasSize(2);
        assertThat(((Number) runs.get(1).get("claimed_count")).intValue()).isZero();
        assertThat(runs.get(1).get("status")).isEqualTo("SUCCESS");

        Registered reRegistered = registerWithEmail(seller.email(), "new-owner", false);
        assertThat(reRegistered.id()).isNotEqualTo(seller.id());
        assertThat(login(seller.email()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-145, AC-226: paid orders and open auctions defer, unpaid orders cancel first, 90-day cap")
    void erasure_defersForObligationsAndCancelsUnpaidOrders() {
        Registered counterparty = register("counterparty", false);
        Registered paidBuyer = register("paid", false);
        UUID paidListing = listing(paidBuyer.id(), "ACTIVE", "FIXED_PRICE", "Paid order listing");
        UUID paidOrder = order(paidListing, counterparty.id(), paidBuyer.id(), "PAID");

        Response paidRequest = post("/api/v1/me/privacy/erasure", Map.of(), paidBuyer.token());
        assertThat(paidRequest.status()).isEqualTo(202);
        assertThat(json(paidRequest).get("status").asText()).isEqualTo("DEFERRED");
        assertThat(json(paidRequest).get("deferralReason").asText()).isEqualTo("PAID_ORDER");
        assertThat(json(paidRequest).get("deferredUntil").isNull()).isFalse();
        Response paidLogin = login(paidBuyer.email());
        assertThat(paidLogin.status()).as(paidLogin.body()).isEqualTo(200);
        assertThat(json(paidLogin).get("privacy").get("status").asText()).isEqualTo("DEFERRED");
        assertThat(json(paidLogin).get("privacy").get("deferralReason").asText()).isEqualTo("PAID_ORDER");
        assertThat(json(paidLogin).get("privacy").get("deferredUntil").isNull()).isFalse();
        assertThat(jdbc.queryForObject("SELECT deferral_reason FROM privacy_request WHERE user_id = ?::uuid "
                + "AND type = 'ERASURE'", String.class, paidBuyer.id().toString())).isEqualTo("PAID_ORDER");
        backdateGrace(paidBuyer.id());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                paidBuyer.id().toString())).isEqualTo("PENDING_DELETION");
        assertThat(jdbc.queryForObject("SELECT status FROM privacy_request WHERE user_id = ?::uuid "
                + "AND type = 'ERASURE'", String.class, paidBuyer.id().toString())).isEqualTo("DEFERRED");
        jdbc.update("UPDATE marketplace_order SET status = 'COMPLETED', completed_at = now() "
                + "WHERE id = ?::uuid", paidOrder.toString());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                paidBuyer.id().toString())).isEqualTo("DELETED");

        Registered auctionSeller = register("auction", false);
        UUID auctionListing = listing(auctionSeller.id(), "ACTIVE", "AUCTION", "Auction seller item");
        auction(auctionListing, "OPEN");
        Response auctionRequest = post("/api/v1/me/privacy/erasure", Map.of(), auctionSeller.token());
        assertThat(auctionRequest.status()).isEqualTo(202);
        assertThat(json(auctionRequest).get("status").asText()).isEqualTo("DEFERRED");
        backdateGrace(auctionSeller.id());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                auctionSeller.id().toString())).isEqualTo("PENDING_DELETION");
        jdbc.update("UPDATE auction SET status = 'CLOSED_UNSOLD' WHERE listing_id = ?::uuid",
                auctionListing.toString());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                auctionSeller.id().toString())).isEqualTo("DELETED");

        Registered unpaidBuyer = register("unpaid", false);
        UUID unpaidListing = listing(unpaidBuyer.id(), "ACTIVE", "FIXED_PRICE", "Unpaid order listing");
        UUID unpaidOrder = order(unpaidListing, counterparty.id(), unpaidBuyer.id(), "AWAITING_PAYMENT");
        Response unpaidRequest = post("/api/v1/me/privacy/erasure", Map.of(), unpaidBuyer.token());
        assertThat(json(unpaidRequest).get("status").asText()).isEqualTo("REQUESTED");
        assertThat(jdbc.queryForObject("SELECT status FROM marketplace_order WHERE id = ?::uuid", String.class,
                unpaidOrder.toString())).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM marketplace_order WHERE id = ?::uuid",
                String.class, unpaidOrder.toString())).isEqualTo("ACCOUNT_ERASURE");
        backdateGrace(unpaidBuyer.id());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                unpaidBuyer.id().toString())).isEqualTo("DELETED");

        Registered capped = register("capped", false);
        UUID cappedListing = listing(capped.id(), "ACTIVE", "FIXED_PRICE", "Capped order listing");
        order(cappedListing, counterparty.id(), capped.id(), "PAID");
        post("/api/v1/me/privacy/erasure", Map.of(), capped.token());
        jdbc.update("""
                UPDATE privacy_request
                   SET requested_at = now() - interval '91 days', grace_ends_at = now() - interval '1 day',
                       deferred_until = now() - interval '1 day'
                 WHERE user_id = ?::uuid AND type = 'ERASURE'
                """, capped.id().toString());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                capped.id().toString())).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("AC-228: the last active ADMIN cannot erase and changes nothing")
    void lastActiveAdminCannotErase() {
        Registered admin = register("admin", false);
        grantRole(admin.id(), "ADMIN");

        Response refused = post("/api/v1/me/privacy/erasure", Map.of(), admin.token());
        assertThat(refused.status()).isEqualTo(409);
        assertThat(code(refused)).isEqualTo("MARKETPLACE_LAST_ADMIN");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                admin.id().toString())).isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM privacy_request WHERE user_id = ?::uuid",
                admin.id().toString())).isZero();

        Registered second = register("admin2", false);
        grantRole(second.id(), "ADMIN");
        Response accepted = post("/api/v1/me/privacy/erasure", Map.of(), admin.token());
        assertThat(accepted.status()).as(accepted.body()).isEqualTo(202);

        jdbc.update("DELETE FROM user_role WHERE user_id = ?::uuid", second.id().toString());
        backdateGrace(admin.id());
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                admin.id().toString())).isEqualTo("PENDING_DELETION");

        grantRole(second.id(), "ADMIN");
        privacyScheduler.anonymize();
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid", String.class,
                admin.id().toString())).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("AC-162: admin list is paginated metadata only and non-admins are forbidden")
    void adminListIsPaginatedMetadataOnly() {
        Registered admin = register("admin", false);
        grantRole(admin.id(), "ADMIN");
        for (int index = 0; index < 3; index++) {
            Registered user = register("list" + index, false);
            assertThat(post("/api/v1/me/privacy/exports", Map.of(), user.token()).status()).isEqualTo(202);
        }

        Response page = get("/api/v1/admin/privacy/requests?type=EXPORT&page=0&size=2", admin.token());
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        JsonNode body = json(page);
        assertThat(body.get("totalElements").asLong()).isEqualTo(3);
        assertThat(body.get("totalPages").asInt()).isEqualTo(2);
        assertThat(body.get("content").size()).isEqualTo(2);
        JsonNode item = body.get("content").get(0);
        assertThat(item.get("type").asText()).isEqualTo("EXPORT");
        assertThat(item.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(item.get("userId").asText()).isNotBlank();
        assertThat(item.get("requestedAt").asText()).isNotBlank();
        assertThat(item.propertyNames()).doesNotContain("archivePath", "archive_path", "data");
        assertThat(page.body()).doesNotContain("data.json", "Owner bicycle");

        Response filtered = get("/api/v1/admin/privacy/requests?status=COMPLETED&size=100", admin.token());
        assertThat(json(filtered).get("totalElements").asLong()).isEqualTo(3);
        Response invalid = get("/api/v1/admin/privacy/requests?type=BOGUS", admin.token());
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_INVALID_FILTER");

        Registered user = register("plain", false);
        assertThat(get("/api/v1/admin/privacy/requests", user.token()).status()).isEqualTo(403);
        assertThat(http.get("/api/v1/admin/privacy/requests", Map.of()).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-230: admin status transitions are audited once and invalid transitions return 409")
    void adminStatusTransitionsAreAudited() {
        Registered admin = register("admin", false);
        grantRole(admin.id(), "ADMIN");
        Registered user = register("subject", false);
        Response export = post("/api/v1/me/privacy/exports", Map.of(), user.token());
        UUID requestId = UUID.fromString(json(export).get("requestId").asText());
        jdbc.update("UPDATE privacy_request SET status = 'REQUESTED', completed_at = NULL "
                + "WHERE id = ?::uuid", requestId.toString());

        Response invalid = patch("/api/v1/admin/privacy/requests/" + requestId,
                Map.of("status", "DEFERRED"), admin.token());
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");

        Response unknown = patch("/api/v1/admin/privacy/requests/" + UUID.randomUUID(),
                Map.of("status", "COMPLETED"), admin.token());
        assertThat(unknown.status()).isEqualTo(404);

        Response completed = patch("/api/v1/admin/privacy/requests/" + requestId,
                Map.of("status", "COMPLETED"), admin.token());
        assertThat(completed.status()).as(completed.body()).isEqualTo(200);
        assertThat(json(completed).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(json(completed).propertyNames()).doesNotContain("archivePath");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'PRIVACY_REQUEST_STATUS_UPDATED' "
                + "AND target_id = ?::uuid", user.id().toString())).isEqualTo(1);

        Response repeated = patch("/api/v1/admin/privacy/requests/" + requestId,
                Map.of("status", "CANCELLED"), admin.token());
        assertThat(repeated.status()).as(repeated.body()).isEqualTo(409);
        assertThat(code(repeated)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'PRIVACY_REQUEST_STATUS_UPDATED' "
                + "AND target_id = ?::uuid", user.id().toString())).isEqualTo(1);

        Response erasure = post("/api/v1/me/privacy/erasure", Map.of(), user.token());
        UUID erasureId = UUID.fromString(json(erasure).get("requestId").asText());
        Response erasureComplete = patch("/api/v1/admin/privacy/requests/" + erasureId,
                Map.of("status", "COMPLETED"), admin.token());
        assertThat(erasureComplete.status()).as(erasureComplete.body()).isEqualTo(409);
        assertThat(code(erasureComplete)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
        assertThat(jdbc.queryForObject("SELECT status FROM privacy_request WHERE id = ?::uuid",
                String.class, erasureId.toString())).isEqualTo("REQUESTED");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'PRIVACY_REQUEST_STATUS_UPDATED' "
                + "AND target_id = ?::uuid", user.id().toString())).isEqualTo(1);

        Response erasureCancel = patch("/api/v1/admin/privacy/requests/" + erasureId,
                Map.of("status", "CANCELLED"), admin.token());
        assertThat(erasureCancel.status()).as(erasureCancel.body()).isEqualTo(200);
        assertThat(json(erasureCancel).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid",
                String.class, user.id().toString())).isEqualTo("ACTIVE");
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'PRIVACY_REQUEST_STATUS_UPDATED' "
                + "AND target_id = ?::uuid", user.id().toString())).isEqualTo(2);

        Registered second = register("subject2", false);
        Response secondExport = post("/api/v1/me/privacy/exports", Map.of(), second.token());
        UUID secondId = UUID.fromString(json(secondExport).get("requestId").asText());
        jdbc.update("UPDATE privacy_request SET status = 'REQUESTED', completed_at = NULL "
                + "WHERE id = ?::uuid", secondId.toString());
        Response cancelledExport = patch("/api/v1/admin/privacy/requests/" + secondId,
                Map.of("status", "CANCELLED"), admin.token());
        assertThat(cancelledExport.status()).as(cancelledExport.body()).isEqualTo(200);
        assertThat(json(cancelledExport).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(json(cancelledExport).propertyNames()).doesNotContain("archivePath");
    }

    @Test
    @DisplayName("AC-147: retention deletes only expired rows once and records the run")
    void retentionDeletesExpiredRowsOnce() {
        String user = TOMBSTONE;
        jdbc.update("INSERT INTO refresh_token (user_id, family_id, token_hash, issued_at, expires_at) "
                + "VALUES (?::uuid, gen_random_uuid(), decode(md5(random()::text), 'hex'), "
                + "now() - interval '60 days', now() - interval '40 days')", user);
        jdbc.update("INSERT INTO refresh_token (user_id, family_id, token_hash, issued_at, expires_at) "
                + "VALUES (?::uuid, gen_random_uuid(), decode(md5(random()::text), 'hex'), "
                + "now(), now() + interval '14 days')", user);
        jdbc.update("INSERT INTO login_attempt (user_id, email_hash, success, attempted_at) "
                + "VALUES (?::uuid, 'old', true, now() - interval '120 days')", user);
        jdbc.update("INSERT INTO login_attempt (user_id, email_hash, success, attempted_at) "
                + "VALUES (?::uuid, 'new', true, now())", user);
        jdbc.update("INSERT INTO idempotency_key (user_id, key, endpoint, request_hash, created_at) "
                + "VALUES (?::uuid, 'old-key', '/test', 'hash', now() - interval '48 hours')", user);
        jdbc.update("INSERT INTO idempotency_key (user_id, key, endpoint, request_hash, created_at) "
                + "VALUES (?::uuid, 'new-key', '/test', 'hash', now())", user);
        jdbc.update("INSERT INTO metric_daily (metric_name, stat_date, value) "
                + "VALUES ('old.metric', current_date - 800, 1)");
        jdbc.update("INSERT INTO metric_daily (metric_name, stat_date, value) "
                + "VALUES ('retained.metric', current_date - 400, 1)");
        jdbc.update("INSERT INTO metric_daily (metric_name, stat_date, value) "
                + "VALUES ('new.metric', current_date, 1)");
        jdbc.update("INSERT INTO audit_log (action, created_at) "
                + "VALUES ('OLD_AUDIT', now() - interval '400 days')");

        UUID bannerMedia = UUID.randomUUID();
        jdbc.update("INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size, "
                + "status) VALUES (?::uuid, ?::uuid, ?, 'BANNER', 'image/png', 1, 'READY')",
                bannerMedia.toString(), user, "retention/" + bannerMedia);
        UUID banner = UUID.randomUUID();
        jdbc.update("INSERT INTO banner (id, title, media_id, alt_text, target_url, slot, starts_at, ends_at, "
                + "created_by) VALUES (?::uuid, 'Retention banner', ?::uuid, 'Retention banner', "
                + "'https://example.test/banner', 'HOME_HERO', now() - interval '1 day', now() + interval '1 day', "
                + "?::uuid)", banner.toString(), bannerMedia.toString(), user);
        jdbc.update("INSERT INTO banner_daily_stat (banner_id, stat_date, impressions, clicks) "
                + "VALUES (?::uuid, current_date - 800, 1, 0)", banner.toString());
        jdbc.update("INSERT INTO banner_daily_stat (banner_id, stat_date, impressions, clicks) "
                + "VALUES (?::uuid, current_date, 1, 0)", banner.toString());

        Registered exporter = register("retention-exporter", false);
        Response export = post("/api/v1/me/privacy/exports", Map.of(), exporter.token());
        UUID exportId = UUID.fromString(json(export).get("requestId").asText());
        jdbc.update("UPDATE privacy_request SET archive_expires_at = now() - interval '1 day' "
                + "WHERE id = ?::uuid", exportId.toString());

        privacyScheduler.retain();
        assertThat(count("SELECT count(*) FROM refresh_token")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM login_attempt")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM idempotency_key")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM metric_daily WHERE metric_name IN ('retained.metric', 'new.metric')"))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM metric_daily WHERE metric_name = 'old.metric'")).isZero();
        assertThat(count("SELECT count(*) FROM metric_daily WHERE metric_name = 'retained.metric'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM banner_daily_stat")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT archive_path FROM privacy_request WHERE id = ?::uuid",
                String.class, exportId.toString())).isNull();
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'OLD_AUDIT'")).isEqualTo(1);
        Map<String, Object> firstRun = jdbc.queryForMap("SELECT claimed_count, failed_count, status "
                + "FROM scheduled_job_run WHERE job_name = 'privacy-retention' ORDER BY id DESC LIMIT 1");
        assertThat(firstRun.get("status")).isEqualTo("SUCCESS");
        assertThat(((Number) firstRun.get("claimed_count")).intValue()).isEqualTo(6);

        privacyScheduler.retain();
        assertThat(count("SELECT count(*) FROM refresh_token")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM login_attempt")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM idempotency_key")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM metric_daily WHERE metric_name IN ('retained.metric', 'new.metric')"))
                .isEqualTo(2);
        assertThat(count("SELECT count(*) FROM banner_daily_stat")).isEqualTo(1);
        Map<String, Object> secondRun = jdbc.queryForMap("SELECT claimed_count, status "
                + "FROM scheduled_job_run WHERE job_name = 'privacy-retention' ORDER BY id DESC LIMIT 1");
        assertThat(((Number) secondRun.get("claimed_count")).intValue()).isZero();
    }

    @Test
    @DisplayName("AC-146: consent evidence is versioned, marketing withdraws immediately and "
            + "contact sharing is audited")
    void consentCaptureAndMarketingWithdrawal() {
        Registered basic = register("basic", false);
        assertThat(consentTypes(basic.id())).containsExactlyInAnyOrder("TERMS", "PRIVACY");
        assertThat(jdbc.queryForObject("SELECT document_version FROM consent_record WHERE user_id = ?::uuid "
                + "AND consent_type = 'TERMS'", String.class, basic.id().toString())).isEqualTo(TERMS_VERSION);

        Registered marketing = register("marketing", true);
        assertThat(consentTypes(marketing.id())).contains("MARKETING");
        assertThat(activeMarketing(marketing.id())).isEqualTo(1);

        Response withdrawn = patch("/api/v1/me", Map.of("marketingOptIn", false), marketing.token());
        assertThat(withdrawn.status()).as(withdrawn.body()).isEqualTo(200);
        assertThat(activeMarketing(marketing.id())).isZero();
        assertThat(count("SELECT count(*) FROM consent_record WHERE user_id = ?::uuid "
                + "AND consent_type = 'MARKETING' AND revoked_at IS NOT NULL",
                marketing.id().toString())).isEqualTo(1);
        assertThat(get("/api/v1/me", marketing.token()).status()).isEqualTo(200);
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'MARKETING_CONSENT_WITHDRAWN' "
                + "AND actor_id = ?::uuid", marketing.id().toString())).isEqualTo(1);

        assertThat(patch("/api/v1/me", Map.of("marketingOptIn", true), marketing.token()).status())
                .isEqualTo(200);
        assertThat(activeMarketing(marketing.id())).isEqualTo(1);

        assertThat(patch("/api/v1/me", Map.of("contactSharingEnabled", true), marketing.token()).status())
                .isEqualTo(200);
        assertThat(count("SELECT count(*) FROM consent_record WHERE user_id = ?::uuid "
                + "AND consent_type = 'CONTACT_SHARING' AND revoked_at IS NULL",
                marketing.id().toString())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'CONTACT_SHARING_ENABLED' "
                + "AND actor_id = ?::uuid", marketing.id().toString())).isEqualTo(1);
        assertThat(patch("/api/v1/me", Map.of("contactSharingEnabled", false), marketing.token()).status())
                .isEqualTo(200);
        assertThat(count("SELECT count(*) FROM audit_log WHERE action = 'CONTACT_SHARING_DISABLED' "
                + "AND actor_id = ?::uuid", marketing.id().toString())).isEqualTo(1);

        Response noConsent = http.post("/api/v1/auth/register", json(Map.of(
                "email", "no-consent-" + UUID.randomUUID() + "@example.test",
                "password", PASSWORD,
                "displayName", "No consent",
                "acceptedTerms", false,
                "acceptedPrivacy", true,
                "termsVersion", TERMS_VERSION,
                "privacyVersion", PRIVACY_VERSION)), Map.of("Content-Type", "application/json"));
        assertThat(noConsent.status()).isEqualTo(400);
        assertThat(code(noConsent)).isEqualTo("MARKETPLACE_CONSENT_REQUIRED");
    }

    private Registered register(String prefix, boolean marketingOptIn) {
        String email = prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        return registerWithEmail(email, prefix, marketingOptIn);
    }

    private Registered registerWithEmail(String email, String displayName, boolean marketingOptIn) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", "Test " + displayName);
        body.put("phone", PHONE);
        body.put("city", "Berlin");
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("marketingOptIn", marketingOptIn);
        body.put("termsVersion", TERMS_VERSION);
        body.put("privacyVersion", PRIVACY_VERSION);
        Response response = http.post("/api/v1/auth/register", json(body),
                Map.of("Content-Type", "application/json"));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode json = json(response);
        return new Registered(UUID.fromString(json.get("user").get("id").asText()), email,
                json.get("accessToken").asText());
    }

    private Response login(String email) {
        return http.post("/api/v1/auth/login", json(Map.of("email", email, "password", PASSWORD)),
                Map.of("Content-Type", "application/json"));
    }

    private Response get(String path, String token) {
        return http.get(path, bearer(token));
    }

    private Response post(String path, Object body, String token) {
        return http.post(path, json(body), headers(token));
    }

    private Response patch(String path, Object body, String token) {
        return http.exchange("PATCH", path, headers(token), json(body));
    }

    private static Map<String, String> headers(String token) {
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
    }

    private static Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    private UUID listing(UUID sellerId, String status, String saleMode, String title) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', ?, ?, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                title + " " + id.toString().substring(0, 8),
                "A complete description long enough for the listing validation rule.", saleMode, status,
                "FIXED_PRICE".equals(saleMode) ? 2500 : null);
        return id;
    }

    private UUID media(UUID ownerId, UUID listingId) {
        UUID id = UUID.randomUUID();
        String relative = "listings/" + ownerId + "/" + id + ".png";
        try {
            Path target = MEDIA_ROOT.resolve(relative);
            Files.createDirectories(target.getParent());
            Files.write(target, PNG);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media file", ex);
        }
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size,
                    width, height, status, completed_at)
                VALUES (?::uuid, ?::uuid, ?, 'LISTING', 'image/png', ?, 400, 400, 'ATTACHED', now())
                """, id.toString(), ownerId.toString(), relative, PNG.length);
        jdbc.update("""
                INSERT INTO listing_image (listing_id, media_id, object_key, content_type, byte_size,
                    width, height, position, is_primary)
                VALUES (?::uuid, ?::uuid, ?, 'image/png', ?, 400, 400, 0, true)
                """, listingId.toString(), id.toString(), relative, PNG.length);
        return id;
    }

    private UUID comment(UUID listingId, UUID authorId, String body) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO listing_comment (id, listing_id, author_id, body) "
                + "VALUES (?::uuid, ?::uuid, ?::uuid, ?)", id.toString(), listingId.toString(),
                authorId.toString(), body);
        return id;
    }

    private UUID thread(UUID listingId, UUID buyerId, UUID sellerId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inquiry_thread (id, listing_id, buyer_id, seller_id) "
                + "VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid)", id.toString(), listingId.toString(),
                buyerId.toString(), sellerId.toString());
        return id;
    }

    private UUID message(UUID threadId, UUID senderId, String body) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inquiry_message (id, thread_id, sender_id, body) "
                + "VALUES (?::uuid, ?::uuid, ?::uuid, ?)", id.toString(), threadId.toString(),
                senderId.toString(), body);
        return id;
    }

    private UUID order(UUID listingId, UUID buyerId, UUID sellerId, String status) {
        UUID id = UUID.randomUUID();
        boolean paid = "PAID".equals(status) || "COMPLETED".equals(status);
        boolean completed = "COMPLETED".equals(status);
        jdbc.update("""
                INSERT INTO marketplace_order (id, listing_id, buyer_id, seller_id, origin, sale_mode,
                    item_price_minor, fee_minor, total_minor, status, payment_due_at, paid_at, completed_at,
                    created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'BUY_NOW', 'FIXED_PRICE', 2500, 100, 2600, ?,
                    now() + interval '1 day', ?, ?, now(), now())
                """, id.toString(), listingId.toString(), buyerId.toString(), sellerId.toString(), status,
                paid ? java.sql.Timestamp.from(Instant.now()) : null,
                completed ? java.sql.Timestamp.from(Instant.now()) : null);
        return id;
    }

    private void rating(UUID orderId, UUID listingId, UUID buyerId, int stars) {
        jdbc.update("INSERT INTO order_rating (order_id, listing_id, buyer_id, stars) "
                + "VALUES (?::uuid, ?::uuid, ?::uuid, ?)", orderId.toString(), listingId.toString(),
                buyerId.toString(), stars);
    }

    private void auction(UUID listingId, String status) {
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at,
                    status)
                VALUES (?::uuid, 1000, 100, now() - interval '1 day', now() + interval '1 day', ?)
                """, listingId.toString(), status);
    }

    private UUID report(UUID listingId, UUID reporterId, String details) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO report (id, listing_id, reporter_id, reason_code, details) "
                + "VALUES (?::uuid, ?::uuid, ?::uuid, 'OTHER', ?)", id.toString(), listingId.toString(),
                reporterId.toString(), details);
        return id;
    }

    private void grantRole(UUID userId, String role) {
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?::uuid, ?) ON CONFLICT DO NOTHING",
                userId.toString(), role);
    }

    private void backdateGrace(UUID userId) {
        jdbc.update("UPDATE privacy_request SET grace_ends_at = now() - interval '1 minute' "
                + "WHERE user_id = ?::uuid AND type = 'ERASURE'", userId.toString());
    }

    private int activeRefreshTokens(UUID userId) {
        return count("SELECT count(*) FROM refresh_token WHERE user_id = ?::uuid AND revoked_at IS NULL",
                userId.toString());
    }

    private int activeMarketing(UUID userId) {
        return count("SELECT count(*) FROM consent_record WHERE user_id = ?::uuid "
                + "AND consent_type = 'MARKETING' AND revoked_at IS NULL", userId.toString());
    }

    private List<String> consentTypes(UUID userId) {
        return jdbc.queryForList("SELECT consent_type FROM consent_record WHERE user_id = ?::uuid "
                + "ORDER BY consent_type", String.class, userId.toString());
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode json(Response response) {
        return objectMapper.readTree(response.body());
    }

    private static String cookie(Response response) {
        String setCookie = response.header("Set-Cookie");
        assertThat(setCookie).isNotNull();
        return setCookie.split(";", 2)[0];
    }

    private String code(Response response) {
        return json(response).get("code").asText();
    }

    private static List<String> types(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode node : array) {
            values.add(node.get("consent_type").asText());
        }
        return values;
    }

    private static List<String> ids(JsonNode array) {
        List<String> values = new ArrayList<>();
        for (JsonNode node : array) {
            values.add(node.get("id").asText());
        }
        return values;
    }

    private static Map<String, byte[]> unzip(byte[] archive) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        return entries;
    }

    private static Path createMediaRoot() {
        try {
            return Files.createTempDirectory("marketplace-privacy-media");
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media root", ex);
        }
    }

    private record Registered(UUID id, String email, String token) {
    }
}
