package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.marketplace.platform.infrastructure.web.CorrelationIdFilter;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import com.marketplace.platform.observability.PiiDenyList;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import com.marketplace.trading.application.CloseDueAuctions;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-012")
@Tag("regression")
@DisplayName("FEAT-012: telemetry, metrics and audit observability")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.media.uploads-per-hour=1000",
        "marketplace.media.gc-initial-delay-ms=86400000",
        "marketplace.media.gc-interval-ms=86400000",
        "marketplace.trading.job-initial-delay-ms=86400000",
        "marketplace.trading.job-interval-ms=86400000",
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000"
})
class Feature012IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final String PHONE = "+4915112345678";
    private static final String TARGET = "https://example.test/winter-sale";
    private static final Path MEDIA_ROOT = createMediaRoot();
    private static final byte[] PNG = png();

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CloseDueAuctions closeDueAuctions;

    @Autowired
    private MetricRecorder metricRecorder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private HttpTestClient http;
    private UUID category;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        registry.add("marketplace.media.root", MEDIA_ROOT::toString);
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("""
                TRUNCATE TABLE metric_daily, scheduled_job_run, audit_log, listing_comment, order_rating,
                    ledger_entry, payment, marketplace_order, bid, auction, listing_image, listing,
                    banner_daily_stat, banner, media_upload, idempotency_key CASCADE
                """);
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("AC-131: registration is counted once per new account")
    void registrationCounterCountsEachAccountOnce() {
        jdbc.execute("TRUNCATE TABLE metric_daily");
        register("reg-one");
        register("reg-two");

        assertThat(metricValue(MetricName.REGISTRATIONS_TOTAL)).isEqualTo(2L);
    }

    @Test
    @DisplayName("AC-131: listing publication is counted once even when publication is replayed")
    void listingPublicationCounterDoesNotDoubleCountReplay() {
        Registered seller = register("publish-seller");
        String listingId = createDraft(seller.token(), "Telemetry camera");
        Response uploaded = upload(seller.token(), "listing.png");
        String mediaId = json(uploaded).get("mediaId").asText();
        assertThat(attach(seller.token(), listingId, mediaId).status()).isEqualTo(200);

        Response published = publish(seller.token(), listingId, 0);
        assertThat(published.status()).as(published.body()).isEqualTo(200);
        Response replay = publish(seller.token(), listingId, 0);
        assertThat(replay.status()).as(replay.body()).isNotEqualTo(200);

        assertThat(metricValue(MetricName.LISTINGS_PUBLISHED_TOTAL)).isEqualTo(1L);
    }

    @Test
    @DisplayName("AC-131: paid order, comment and rating counters count one business event")
    void orderCommentAndRatingCountersAreIdempotent() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = fixedListing(seller.id(), 2500L, "ACTIVE");

        Response comment = post("/api/v1/listings/" + listing + "/comments",
                Map.of("body", "Is this still available?"), buyer.token());
        assertThat(comment.status()).as(comment.body()).isEqualTo(201);

        String orderKey = UUID.randomUUID().toString();
        String paymentKey = UUID.randomUUID().toString();
        JsonNode order = json(createOrder(buyer.token(), listing, orderKey));
        Response paid = pay(buyer.token(), order.get("id").asText(), paymentKey);
        assertThat(paid.status()).as(paid.body()).isEqualTo(200);
        Response replay = pay(buyer.token(), order.get("id").asText(), paymentKey);
        assertThat(replay.status()).as(replay.body()).isEqualTo(200);

        Response confirmed = post("/api/v1/orders/" + order.get("id").asText() + "/confirm-receipt",
                Map.of(), buyer.token());
        assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(200);
        Response rated = rate(buyer.token(), order.get("id").asText(), 5);
        assertThat(rated.status()).as(rated.body()).isEqualTo(201);
        Response duplicate = rate(buyer.token(), order.get("id").asText(), 4);
        assertThat(duplicate.status()).as(duplicate.body()).isEqualTo(409);

        assertThat(metricValue(MetricName.COMMENTS_TOTAL)).isEqualTo(1L);
        assertThat(metricValue(MetricName.ORDERS_PAID_TOTAL)).isEqualTo(1L);
        assertThat(metricValue(MetricName.RATINGS_TOTAL)).isEqualTo(1L);
        assertThat(metricValue(MetricName.RATING_SCORE_TOTAL)).isEqualTo(5L);
    }

    @Test
    @DisplayName("AC-131: accepted bid is counted once when the idempotency key is replayed")
    void acceptedBidCounterDoesNotDoubleCountReplay() {
        Registered seller = register("bid-seller");
        Registered bidder = register("bidder");
        UUID listing = auctionListing(seller.id(), 1000L);

        String key = UUID.randomUUID().toString();
        Response first = bid(bidder.token(), listing, 1000L, key);
        assertThat(first.status()).as(first.body()).isEqualTo(201);
        Response replay = bid(bidder.token(), listing, 1000L, key);
        assertThat(replay.status()).as(replay.body()).isEqualTo(201);

        assertThat(metricValue(MetricName.BIDS_ACCEPTED_TOTAL)).isEqualTo(1L);
    }

    @Test
    @DisplayName("AC-131: each banner impression and click request increments exactly once")
    void bannerImpressionAndClickCounters() {
        Registered admin = admin();
        UUID mediaId = media(admin.id(), "banner");
        Response created = post("/api/v1/admin/banners",
                bannerBody(mediaId, "HOME_HERO", 10, activeWindow()), admin.token());
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String bannerId = json(created).get("id").asText();

        Response impression = http.post("/api/v1/banners/" + bannerId + "/impression", "{}", Map.of());
        assertThat(impression.status()).isEqualTo(204);
        Response click = http.get("/api/v1/banners/" + bannerId + "/click", Map.of());
        assertThat(click.status()).isEqualTo(302);

        assertThat(metricValue(MetricName.BANNER_IMPRESSIONS_TOTAL)).isEqualTo(1L);
        assertThat(metricValue(MetricName.BANNER_CLICKS_TOTAL)).isEqualTo(1L);
    }

    @Test
    @DisplayName("AC-132, AC-138: admin metrics expose only registered series, including comments and rating average")
    void adminMetricsApiReturnsClosedSeriesSet() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        for (MetricName metric : MetricName.values()) {
            if (metric.stored()) {
                jdbc.update("""
                        INSERT INTO metric_daily (metric_name, stat_date, value)
                        VALUES (?, ?, ?)
                        ON CONFLICT (metric_name, stat_date) DO UPDATE SET value = EXCLUDED.value
                        """, metric.metricName(), java.sql.Date.valueOf(today), sampleValue(metric));
            }
        }
        jdbc.update("""
                INSERT INTO scheduled_job_run (job_name, started_at, finished_at, status, claimed_count,
                    failed_count)
                VALUES ('auction-close', now(), now(), 'FAILED', 4, 1)
                """);
        Registered admin = admin();

        Response response = get("/api/v1/admin/metrics?from=" + today + "&to=" + today, admin.token());
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        JsonNode body = json(response);
        assertThat(body.get("from").asText()).isEqualTo(today.toString());
        assertThat(body.get("to").asText()).isEqualTo(today.toString());
        JsonNode series = body.get("metrics");
        assertThat(series.size()).isEqualTo(MetricName.values().length);
        for (JsonNode item : series) {
            assertThat(MetricName.isRegistered(item.get("name").asText())).isTrue();
        }
        assertThat(valueOn(series, MetricName.COMMENTS_TOTAL, today)).isEqualTo(4L);
        assertThat(valueOn(series, MetricName.RATINGS_TOTAL, today)).isEqualTo(2L);
        assertThat(valueOn(series, MetricName.RATING_AVERAGE_MILLI, today)).isEqualTo(4500L);
        assertThat(valueOn(series, MetricName.SCHEDULED_JOB_FAILURES_TOTAL, today)).isEqualTo(1L);
        assertThat(response.body()).doesNotContain("email", "phone", "actorId", "metadata");
    }

    @Test
    @DisplayName("AC-132, AC-138: invalid metrics ranges return field-level 400")
    void adminMetricsRejectsInvalidRange() {
        Registered admin = admin();

        Response inverted = get("/api/v1/admin/metrics?from=2026-03-14&to=2026-03-10", admin.token());
        assertThat(inverted.status()).isEqualTo(400);
        assertThat(code(inverted)).isEqualTo("MARKETPLACE_INVALID_FILTER");
        assertThat(inverted.body()).contains("to");

        Response malformed = get("/api/v1/admin/metrics?from=not-a-date&to=2026-03-10", admin.token());
        assertThat(malformed.status()).isEqualTo(400);
        assertThat(code(malformed)).isEqualTo("MARKETPLACE_INVALID_FILTER");

        Response tooWide = get("/api/v1/admin/metrics?from=2024-01-01&to=2026-03-10", admin.token());
        assertThat(tooWide.status()).isEqualTo(400);
    }

    @Test
    @DisplayName("AC-132: a valid empty date range returns 200 with empty points")
    void adminMetricsEmptyRangeReturnsEmptySeries() {
        Registered admin = admin();

        Response response = get("/api/v1/admin/metrics?from=2020-01-01&to=2020-01-02", admin.token());
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        JsonNode series = json(response).get("metrics");
        assertThat(series.size()).isEqualTo(MetricName.values().length);
        for (JsonNode item : series) {
            assertThat(item.get("points").size()).isZero();
        }
    }

    @Test
    @DisplayName("CR-002: a metric insert failure does not roll back the business write")
    void metricFailureDoesNotRollBackBusinessTransaction() {
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION feature012_fail_metric_daily() RETURNS trigger
                LANGUAGE plpgsql AS $$
                BEGIN
                    RAISE EXCEPTION 'metric write blocked';
                END;
                $$
                """);
        jdbc.execute("""
                CREATE TRIGGER feature012_fail_metric_daily
                BEFORE INSERT ON metric_daily
                FOR EACH ROW EXECUTE FUNCTION feature012_fail_metric_daily()
                """);
        try {
            Registered registered = register("metric-failure-user");
            Long persisted = jdbc.queryForObject("SELECT count(*) FROM app_user WHERE email = ?",
                    Long.class, registered.email());
            assertThat(persisted).isEqualTo(1L);
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS feature012_fail_metric_daily ON metric_daily");
            jdbc.execute("DROP FUNCTION IF EXISTS feature012_fail_metric_daily()");
        }
    }

    @Test
    @DisplayName("AC-131: a metric increment rolls back with the business transaction")
    void metricIncrementRollsBackWithBusinessTransaction() {
        jdbc.execute("TRUNCATE TABLE metric_daily");
        long before = metricValue(MetricName.COMMENTS_TOTAL);

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            metricRecorder.increment(MetricName.COMMENTS_TOTAL);
            assertThat(metricValue(MetricName.COMMENTS_TOTAL)).isEqualTo(before + 1);
            throw new IllegalStateException("business rollback");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(metricValue(MetricName.COMMENTS_TOTAL)).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-133: request logs carry correlation id, route template, status and duration without PII")
    void requestLogIsStructuredAndPiiFree() {
        Logger logger = (Logger) LoggerFactory.getLogger(CorrelationIdFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        String correlationId = UUID.randomUUID().toString();
        try {
            Response response = http.get("/api/v1/categories",
                    Map.of("X-Correlation-Id", correlationId));
            assertThat(response.status()).isEqualTo(200);

            ILoggingEvent event = appender.list.stream()
                    .filter(item -> item.getMessage().equals("request completed"))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("Request log event not found"));
            Map<String, String> mdc = event.getMDCPropertyMap();
            assertThat(mdc.get(CorrelationIdFilter.MDC_KEY)).isEqualTo(correlationId);
            assertThat(mdc.get(CorrelationIdFilter.MDC_EVENT)).isEqualTo("http_request");
            assertThat(mdc.get(CorrelationIdFilter.MDC_ROUTE)).isEqualTo("/api/v1/categories");
            assertThat(mdc.get(CorrelationIdFilter.MDC_METHOD)).isEqualTo("GET");
            assertThat(mdc.get(CorrelationIdFilter.MDC_STATUS)).isEqualTo("200");
            assertThat(mdc.get(CorrelationIdFilter.MDC_DURATION_MS)).isNotBlank();
            PiiDenyList.assertClean(appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
        } finally {
            logger.detachAppender(appender);
        }

        List<String> syntheticPii = List.of(
                "contact jane@example.com",
                "Authorization: Bearer abcdefghijklmnop",
                "{\"body\":\"a private message\"}");
        assertThat(PiiDenyList.violations(syntheticPii)).contains("email", "bearer-token", "message-body");
        assertThatThrownBy(() -> PiiDenyList.assertClean(syntheticPii))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("AC-134, AC-192: Prometheus exposes HTTP metrics without user ids, emails or tokens")
    void actuatorPrometheusExposesHttpMetrics() {
        Registered user = register("prometheus-user");
        Response categories = http.get("/api/v1/categories");
        assertThat(categories.status()).isEqualTo(200);

        Response prometheus = http.get("/actuator/prometheus");
        assertThat(prometheus.status()).as(prometheus.body()).isEqualTo(200);
        assertThat(prometheus.body()).contains("http_server_requests_seconds");
        assertThat(prometheus.body()).contains("marketplace_registrations_total");
        assertThat(prometheus.body())
                .doesNotContain(user.email())
                .doesNotContain(user.token())
                .doesNotContain(user.id().toString())
                .doesNotContain(PHONE);
    }

    @Test
    @DisplayName("AC-135: audit API filters by target and actor, paginates and never returns metadata")
    void auditApiIsReadOnlyFilterableAndPiiFree() {
        Registered admin = admin();
        Registered other = register("audit-other");
        UUID actor = admin.id();
        UUID target = UUID.randomUUID();
        UUID otherActor = other.id();
        insertAudit(actor, "HIDE_LISTING", "LISTING", target, "PROHIBITED_ITEM", "corr-1",
                "{\"email\":\"leak@example.test\",\"note\":\"private\"}");
        insertAudit(actor, "UNHIDE_LISTING", "LISTING", target, null, "corr-2", "{}");
        insertAudit(otherActor, "SUSPEND_USER", "USER", UUID.randomUUID(), "FRAUD", "corr-3", "{}");

        Response filtered = get("/api/v1/admin/audit?targetType=LISTING&targetId=" + target
                + "&actorId=" + actor + "&page=0&size=1", admin.token());
        assertThat(filtered.status()).as(filtered.body()).isEqualTo(200);
        JsonNode page = json(filtered);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
        assertThat(page.get("content").size()).isEqualTo(1);
        JsonNode entry = page.get("content").get(0);
        assertThat(entry.get("action").asText()).isEqualTo("UNHIDE_LISTING");
        assertThat(entry.get("actorId").asText()).isEqualTo(actor.toString());
        assertThat(entry.get("targetId").asText()).isEqualTo(target.toString());
        assertThat(entry.has("metadata")).isFalse();
        assertThat(filtered.body()).doesNotContain("leak@example.test", "metadata", "private");

        Response byActor = get("/api/v1/admin/audit?actorId=" + otherActor, admin.token());
        assertThat(json(byActor).get("totalElements").asLong()).isEqualTo(1);
        assertThat(json(byActor).get("content").get(0).get("action").asText()).isEqualTo("SUSPEND_USER");

        Response secondPage = get("/api/v1/admin/audit?targetType=LISTING&targetId=" + target
                + "&actorId=" + actor + "&page=1&size=1", admin.token());
        assertThat(json(secondPage).get("content").get(0).get("action").asText()).isEqualTo("HIDE_LISTING");

        Response invalid = get("/api/v1/admin/audit?targetId=not-a-uuid", admin.token());
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_INVALID_FILTER");

        Response write = http.post("/api/v1/admin/audit", "{}", bearer(admin.token()));
        assertThat(write.status()).isEqualTo(405);
    }

    @Test
    @DisplayName("AC-135, AC-137: admin metrics and audit are ADMIN-only")
    void adminInsightEndpointsAreAdminOnly() {
        Registered user = register("plain-user");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        for (Registered actor : List.of(user, moderator)) {
            assertThat(get("/api/v1/admin/metrics?from=2026-03-01&to=2026-03-02", actor.token()).status())
                    .isEqualTo(403);
            assertThat(get("/api/v1/admin/audit", actor.token()).status()).isEqualTo(403);
        }
        assertThat(http.get("/api/v1/admin/metrics?from=2026-03-01&to=2026-03-02").status()).isEqualTo(401);
        assertThat(http.get("/api/v1/admin/audit").status()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-135: every scheduled job run records counts and terminal status; failures surface in metrics")
    void scheduledJobRunIsObservable() {
        jdbc.execute("TRUNCATE TABLE scheduled_job_run");
        CloseDueAuctions.JobResult result = closeDueAuctions.runOnce();
        assertThat(result.claimedCount()).isZero();
        assertThat(result.failedCount()).isZero();

        Map<String, Object> run = jdbc.queryForMap("""
                SELECT job_name, status, claimed_count, failed_count
                FROM scheduled_job_run ORDER BY id DESC LIMIT 1
                """);
        assertThat(run.get("job_name")).isEqualTo("auction-close");
        assertThat(run.get("status")).isEqualTo("SUCCESS");
        assertThat(((Number) run.get("claimed_count")).intValue()).isZero();
        assertThat(((Number) run.get("failed_count")).intValue()).isZero();

        jdbc.update("""
                INSERT INTO scheduled_job_run (job_name, started_at, finished_at, status, claimed_count,
                    failed_count)
                VALUES ('auction-close', now(), now(), 'FAILED', 3, 1)
                """);
        Registered admin = admin();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        JsonNode metrics = json(get("/api/v1/admin/metrics?from=" + today + "&to=" + today,
                admin.token())).get("metrics");
        assertThat(valueOn(metrics, MetricName.SCHEDULED_JOB_FAILURES_TOTAL, today)).isEqualTo(1L);
    }

    private long metricValue(MetricName metric) {
        Long value = jdbc.queryForObject("""
                SELECT coalesce(sum(value), 0) FROM metric_daily
                WHERE metric_name = ? AND stat_date = ?
                """, Long.class, metric.metricName(),
                java.sql.Date.valueOf(LocalDate.now(ZoneOffset.UTC)));
        return value == null ? 0 : value;
    }

    private static long valueOn(JsonNode series, MetricName metric, LocalDate date) {
        for (JsonNode item : series) {
            if (!item.get("name").asText().equals(metric.metricName())) {
                continue;
            }
            for (JsonNode point : item.get("points")) {
                if (point.get("date").asText().equals(date.toString())) {
                    return point.get("value").asLong();
                }
            }
        }
        throw new AssertionError("Metric " + metric.metricName() + " not found for " + date);
    }

    private static long sampleValue(MetricName metric) {
        return switch (metric) {
            case COMMENTS_TOTAL -> 4L;
            case RATINGS_TOTAL -> 2L;
            case RATING_SCORE_TOTAL -> 9L;
            case BANNER_IMPRESSIONS_TOTAL -> 7L;
            case BANNER_CLICKS_TOTAL -> 3L;
            default -> 1L;
        };
    }

    private void insertAudit(UUID actor, String action, String targetType, UUID targetId, String reason,
            String correlationId, String metadata) {
        jdbc.update("""
                INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, reason_code,
                    metadata, correlation_id, created_at)
                VALUES (?::uuid, 'ADMIN', ?, ?, ?::uuid, ?, ?::jsonb, ?, now())
                """, actor.toString(), action, targetType, targetId.toString(), reason, metadata,
                correlationId);
    }

    private Registered admin() {
        Registered admin = register("admin");
        grantRole(admin.id(), "ADMIN");
        return admin;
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

    private String createDraft(String token, String title) {
        Response response = post("/api/v1/listings", fixedBody(title), token);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asText();
    }

    private Map<String, Object> fixedBody(String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "A fully working item with a detailed and honest description.");
        body.put("categoryId", category.toString());
        body.put("condition", "GOOD");
        body.put("saleMode", "FIXED_PRICE");
        body.put("price", money(2500L));
        return body;
    }

    private Response upload(String token, String filename) {
        return http.multipart("/api/v1/media/uploads", bearer(token), Map.of("purpose", "LISTING"),
                "file", filename, "image/png", PNG);
    }

    private Response attach(String token, String listingId, String mediaId) {
        return post("/api/v1/listings/" + listingId + "/images",
                Map.of("mediaId", mediaId, "primary", true), token);
    }

    private Response publish(String token, String listingId, int version) {
        return post("/api/v1/listings/" + listingId + "/publish", Map.of("version", version), token);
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
        return post("/api/v1/orders/" + orderId + "/rating", Map.of("stars", stars), token);
    }

    private Response bid(String token, UUID listing, long amountMinor, String key) {
        return http.post("/api/v1/listings/" + listing + "/bids",
                json(Map.of("amount", money(amountMinor))),
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Idempotency-Key", key));
    }

    private UUID fixedListing(UUID sellerId, long priceMinor, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'FIXED_PRICE', ?, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Telemetry camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", status, priceMinor);
        return id;
    }

    private UUID auctionListing(UUID sellerId, long startPriceMinor) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'AUCTION', 'ACTIVE', NULL, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Telemetry auction " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.");
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, min_increment_minor, starts_at, ends_at,
                    status, bid_count)
                VALUES (?::uuid, ?, 100, now() - interval '1 hour', now() + interval '1 day', 'OPEN', 0)
                """, id.toString(), startPriceMinor);
        return id;
    }

    private UUID media(UUID owner, String name) {
        UUID id = UUID.randomUUID();
        String path = "banners/" + name + "-" + id + ".png";
        try {
            Files.createDirectories(MEDIA_ROOT.resolve("banners"));
            Files.write(MEDIA_ROOT.resolve(path), PNG);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not write test media", ex);
        }
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size,
                                          width, height, status)
                VALUES (?::uuid, ?::uuid, ?, 'BANNER', 'image/png', ?, 1280, 720, 'READY')
                """, id.toString(), owner.toString(), path, PNG.length);
        return id;
    }

    private Map<String, Object> bannerBody(UUID mediaId, String slot, int priority, Window window) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Winter sale");
        body.put("mediaId", mediaId);
        body.put("altText", "Winter sale campaign");
        body.put("targetUrl", TARGET);
        body.put("slot", slot);
        body.put("startsAt", window.startsAt());
        body.put("endsAt", window.endsAt());
        body.put("active", true);
        body.put("priority", priority);
        body.put("maxClicks", null);
        return body;
    }

    private static Window activeWindow() {
        Instant now = Instant.now();
        return new Window(now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
    }

    private Response get(String path, String token) {
        return token == null ? http.get(path) : http.get(path, bearer(token));
    }

    private Response post(String path, Object body, String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (token != null) {
            headers.put("Authorization", "Bearer " + token);
        }
        headers.put("Content-Type", "application/json");
        return http.post(path, json(body), headers);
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

    private static Map<String, Object> money(long amountMinor) {
        return Map.of("amountMinor", amountMinor, "currency", "EUR");
    }

    private static byte[] png() {
        try {
            BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create test image", ex);
        }
    }

    private static Path createMediaRoot() {
        try {
            return Files.createTempDirectory("marketplace-telemetry-media-");
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media root", ex);
        }
    }

    private record Registered(UUID id, String email, String token) {
    }

    private record Window(Instant startsAt, Instant endsAt) {
    }
}
