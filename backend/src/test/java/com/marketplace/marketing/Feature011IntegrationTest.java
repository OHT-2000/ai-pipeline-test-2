package com.marketplace.marketing;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

@Tag("feature-011")
@Tag("regression")
@DisplayName("FEAT-011: marketing banners, scheduling and aggregate measurement")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.media.gc-initial-delay-ms=86400000",
        "marketplace.media.gc-interval-ms=86400000"
})
class Feature011IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final String PHONE = "+4915112345678";
    private static final String TARGET = "https://example.test/winter-sale";
    private static final Path MEDIA_ROOT = createMediaRoot();
    private static final byte[] PNG = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private HttpTestClient http;

    @DynamicPropertySource
    static void mediaProperties(DynamicPropertyRegistry registry) {
        registry.add("marketplace.media.root", MEDIA_ROOT::toString);
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE banner_daily_stat, banner CASCADE");
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("TEST-1101 / AC-120: an admin creates a banner and an anonymous visitor receives it")
    void createAndServe() {
        Registered admin = admin();
        UUID media = media(admin.id(), "hero");
        Response created = create(admin.token(), banner(media, "HOME_HERO", 10, null, activeWindow(), true,
                TARGET, "Winter sale up to 50%"));
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode body = json(created);
        UUID id = UUID.fromString(body.get("id").asText());
        assertThat(body.get("slot").asText()).isEqualTo("HOME_HERO");
        assertThat(body.get("imageUrl").asText()).isEqualTo("/api/v1/media/" + media + "/content");
        assertThat(body.get("version").asInt()).isZero();
        assertThat(body.get("active").asBoolean()).isTrue();

        Response publicList = http.get("/api/v1/banners?slot=HOME_HERO");
        assertThat(publicList.status()).as(publicList.body()).isEqualTo(200);
        JsonNode list = json(publicList);
        assertThat(list.isArray()).isTrue();
        assertThat(list.size()).isEqualTo(1);
        JsonNode banner = list.get(0);
        assertThat(banner.get("id").asText()).isEqualTo(id.toString());
        assertThat(banner.get("title").asText()).isEqualTo("Winter sale");
        assertThat(banner.get("imageUrl").asText()).isEqualTo("/api/v1/media/" + media + "/content");
        assertThat(banner.get("altText").asText()).isEqualTo("Winter sale up to 50%");
        assertThat(banner.get("targetUrl").asText()).isEqualTo(TARGET);
        assertThat(banner.get("slot").asText()).isEqualTo("HOME_HERO");
    }

    @Test
    @DisplayName("RULE-1104: the https scheme is accepted case-insensitively and stored lowercase")
    void targetSchemeIsNormalized() {
        Registered admin = admin();
        UUID media = media(admin.id(), "scheme");
        Response created = create(admin.token(), banner(media, "CATALOG_SIDE", 10, null, activeWindow(), true,
                "HTTPS://example.test/sale", "A banner with a mixed-case scheme"));
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        assertThat(json(created).get("targetUrl").asText()).isEqualTo("https://example.test/sale");
    }

    @Test
    @DisplayName("TEST-1102 / AC-121: USER and MODERATOR receive 403 on every admin banner endpoint")
    void adminOnlyManagement() {
        Registered admin = admin();
        UUID media = media(admin.id(), "forbidden");
        UUID id = UUID.fromString(json(create(admin.token(), banner(media, "CATALOG_SIDE", 10, null,
                activeWindow(), true, TARGET, "A banner for access checks"))).get("id").asText());

        Registered user = register("user");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");

        for (Registered actor : List.of(user, moderator)) {
            assertForbidden(get("/api/v1/admin/banners", actor.token()));
            assertForbidden(get("/api/v1/admin/banners/" + id, actor.token()));
            assertForbidden(post("/api/v1/admin/banners", banner(media, "CATALOG_SIDE", 10, null,
                    activeWindow(), true, TARGET, "A forbidden create attempt"), actor.token()));
            assertForbidden(http.exchange("PUT", "/api/v1/admin/banners/" + id,
                    bearer(actor.token()), json(banner(media, "CATALOG_SIDE", 10, null, activeWindow(),
                            true, TARGET, "A forbidden update attempt"))));
            assertForbidden(http.exchange("DELETE", "/api/v1/admin/banners/" + id,
                    bearer(actor.token()), null));
            assertForbidden(get("/api/v1/admin/banners/" + id + "/stats?from=2026-01-01&to=2026-01-02",
                    actor.token()));
        }
    }

    @Test
    @DisplayName("TEST-1103 / AC-122: inactive, future and expired banners are not served; hero serves one")
    void schedulingAndHeroLimit() {
        Registered admin = admin();
        UUID media = media(admin.id(), "schedule");
        UUID activeLow = createBanner(admin.token(), media, "HOME_HERO", 10, null, activeWindow(), true);
        UUID activeHigh = createBanner(admin.token(), media, "HOME_HERO", 20, null, activeWindow(), true);
        createBanner(admin.token(), media, "HOME_HERO", 5, null, activeWindow(), false);
        createBanner(admin.token(), media, "HOME_HERO", 1, null, futureWindow(), true);
        createBanner(admin.token(), media, "HOME_HERO", 1, null, expiredWindow(), true);

        JsonNode hero = okGet("/api/v1/banners?slot=HOME_HERO");
        assertThat(ids(hero)).containsExactly(activeLow.toString());
        assertThat(ids(hero)).doesNotContain(activeHigh.toString());

        for (int i = 0; i < 4; i++) {
            createBanner(admin.token(), media, "CATALOG_SIDE", 10 + i, null, activeWindow(), true);
        }
        JsonNode side = okGet("/api/v1/banners?slot=CATALOG_SIDE");
        assertThat(side.size()).isEqualTo(3);

        Response unknown = http.get("/api/v1/banners?slot=NOT_A_SLOT");
        assertThat(unknown.status()).as(unknown.body()).isEqualTo(400);
        assertThat(code(unknown)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(http.get("/api/v1/banners").status()).isEqualTo(400);
    }

    @Test
    @DisplayName("TEST-1104 / AC-123: impression and click each add exactly one for the UTC day without cookies")
    void measurementIsAnonymousAndExact() {
        Registered admin = admin();
        UUID media = media(admin.id(), "measure");
        UUID id = createBanner(admin.token(), media, "LISTING_DETAIL", 10, null, activeWindow(), true);

        Response impression = http.post("/api/v1/banners/" + id + "/impression", "{}", Map.of());
        assertThat(impression.status()).as(impression.body()).isEqualTo(204);
        assertThat(impression.header("Set-Cookie")).isNull();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<String, Object> afterImpression = stat(id, today);
        assertThat(((Number) afterImpression.get("impressions")).longValue()).isEqualTo(1);
        assertThat(((Number) afterImpression.get("clicks")).longValue()).isZero();

        Response click = http.get("/api/v1/banners/" + id + "/click", Map.of());
        assertThat(click.status()).as(click.body()).isEqualTo(302);
        assertThat(click.header("Location")).isEqualTo(TARGET);
        assertThat(click.header("Set-Cookie")).isNull();
        Map<String, Object> afterClick = stat(id, today);
        assertThat(((Number) afterClick.get("impressions")).longValue()).isEqualTo(1);
        assertThat(((Number) afterClick.get("clicks")).longValue()).isEqualTo(1);

        assertThat(http.post("/api/v1/banners/" + UUID.randomUUID() + "/impression", "{}", Map.of())
                .status()).isEqualTo(404);
        assertThat(http.get("/api/v1/banners/" + UUID.randomUUID() + "/click", Map.of()).status())
                .isEqualTo(404);
    }

    @Test
    @DisplayName("TEST-1105 / AC-124: invalid target, alt text, window and click cap are rejected with 400")
    void validationRejectsUnsafeBanners() {
        Registered admin = admin();
        UUID media = media(admin.id(), "validation");

        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, null, activeWindow(), true,
                "http://example.test/plain", "A valid alt text"), "targetUrl");
        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, null, activeWindow(), true,
                "ftp://example.test/file", "A valid alt text"), "targetUrl");
        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, null, activeWindow(), true,
                "not-a-url", "A valid alt text"), "targetUrl");
        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, null, activeWindow(), true,
                TARGET, "tiny"), "altText");
        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, null,
                new Window(Instant.now().plus(2, ChronoUnit.DAYS), Instant.now().plus(1, ChronoUnit.DAYS)),
                true, TARGET, "A valid alt text"), "endsAt");
        assertValidation(admin.token(), banner(media, "HOME_HERO", 10, 0, activeWindow(), true,
                TARGET, "A valid alt text"), "maxClicks");
        assertValidation(admin.token(), banner(UUID.randomUUID(), "HOME_HERO", 10, null, activeWindow(),
                true, TARGET, "A valid alt text"), "mediaId");
        assertValidation(admin.token(), banner(media, "NOT_A_SLOT", 10, null, activeWindow(), true,
                TARGET, "A valid alt text"), "slot");
    }

    @Test
    @DisplayName("TEST-1106 / AC-125: soft delete hides a banner but keeps its daily statistics")
    void softDeleteKeepsStatistics() {
        Registered admin = admin();
        UUID media = media(admin.id(), "delete");
        UUID id = createBanner(admin.token(), media, "HOME_HERO", 10, null, activeWindow(), true);
        assertThat(http.post("/api/v1/banners/" + id + "/impression", "{}", Map.of()).status()).isEqualTo(204);
        assertThat(http.get("/api/v1/banners/" + id + "/click", Map.of()).status()).isEqualTo(302);

        Response deleted = http.exchange("DELETE", "/api/v1/admin/banners/" + id, bearer(admin.token()), null);
        assertThat(deleted.status()).as(deleted.body()).isEqualTo(204);
        assertThat(okGet("/api/v1/banners?slot=HOME_HERO").size()).isZero();

        JsonNode single = adminBanner(admin.token(), id);
        assertThat(single.get("deleted").asBoolean()).isTrue();
        assertThat(single.get("active").asBoolean()).isFalse();
        assertThat(single.get("deletedAt").isNull()).isFalse();

        JsonNode stats = okGet("/api/v1/admin/banners/" + id + "/stats?from="
                + LocalDate.now(ZoneOffset.UTC) + "&to=" + LocalDate.now(ZoneOffset.UTC), admin.token());
        assertThat(stats.size()).isEqualTo(1);
        assertThat(stats.get(0).get("impressions").asLong()).isEqualTo(1);
        assertThat(stats.get(0).get("clicks").asLong()).isEqualTo(1);

        assertThat(http.exchange("DELETE", "/api/v1/admin/banners/" + id, bearer(admin.token()), null)
                .status()).isEqualTo(404);
        assertThat(http.post("/api/v1/banners/" + id + "/impression", "{}", Map.of()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("TEST-1107 / AC-128: after the click cap is reached the banner is not served and clicks 404")
    void clickCapStopsServing() {
        Registered admin = admin();
        UUID media = media(admin.id(), "cap");
        UUID id = createBanner(admin.token(), media, "HOME_HERO", 10, 10, activeWindow(), true);

        for (int i = 0; i < 10; i++) {
            Response click = http.get("/api/v1/banners/" + id + "/click", Map.of());
            assertThat(click.status()).as("click %d: %s", i + 1, click.body()).isEqualTo(302);
            assertThat(click.header("Location")).isEqualTo(TARGET);
        }
        assertThat(okGet("/api/v1/banners?slot=HOME_HERO").size()).isZero();
        Response eleventh = http.get("/api/v1/banners/" + id + "/click", Map.of());
        assertThat(eleventh.status()).as(eleventh.body()).isEqualTo(404);
        assertThat(code(eleventh)).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(eleventh.header("Location")).isNull();

        JsonNode stats = okGet("/api/v1/admin/banners/" + id + "/stats?from="
                + LocalDate.now(ZoneOffset.UTC) + "&to=" + LocalDate.now(ZoneOffset.UTC), admin.token());
        assertThat(stats.get(0).get("clicks").asLong()).isEqualTo(10);

        JsonNode single = adminBanner(admin.token(), id);
        assertThat(single.get("deleted").asBoolean()).isFalse();
        assertThat(single.get("maxClicks").asInt()).isEqualTo(10);
    }

    @Test
    @DisplayName("TEST-1110 / AC-223: statistics cover every UTC day in the inclusive range with zeros")
    void statisticsAreZeroFilledAndRangeIsValidated() {
        Registered admin = admin();
        UUID media = media(admin.id(), "stats");
        UUID id = createBanner(admin.token(), media, "HOME_HERO", 10, null, activeWindow(), true);
        LocalDate base = LocalDate.of(2026, 3, 10);
        jdbc.update("""
                INSERT INTO banner_daily_stat (banner_id, stat_date, impressions, clicks)
                VALUES (?::uuid, ?, 4, 2)
                """, id.toString(), java.sql.Date.valueOf(base.plusDays(2)));

        JsonNode rows = okGet("/api/v1/admin/banners/" + id + "/stats?from=" + base + "&to="
                + base.plusDays(4), admin.token());
        assertThat(rows.size()).isEqualTo(5);
        assertThat(rows.get(0).get("date").asText()).isEqualTo("2026-03-10");
        assertThat(rows.get(0).get("impressions").asLong()).isZero();
        assertThat(rows.get(2).get("date").asText()).isEqualTo("2026-03-12");
        assertThat(rows.get(2).get("impressions").asLong()).isEqualTo(4);
        assertThat(rows.get(2).get("clicks").asLong()).isEqualTo(2);
        assertThat(rows.get(4).get("date").asText()).isEqualTo("2026-03-14");
        assertThat(rows.get(4).get("clicks").asLong()).isZero();

        assertInvalidFilter(admin.token(), id, "from=2026-03-14&to=2026-03-10");
        assertInvalidFilter(admin.token(), id, "from=not-a-date&to=2026-03-10");
        assertInvalidFilter(admin.token(), id, "from=2026-03-10");
        assertInvalidFilter(admin.token(), id, "");
        assertThat(get("/api/v1/admin/banners/" + UUID.randomUUID() + "/stats?from=2026-03-10&to=2026-03-11",
                admin.token()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("TEST-1111 / AC-224: priority ascending with newest-first ties and all exclusions")
    void orderingAndExclusions() {
        Registered admin = admin();
        UUID media = media(admin.id(), "ordering");
        Instant base = Instant.parse("2026-04-01T00:00:00Z");

        UUID low = createBanner(admin.token(), media, "CATALOG_SIDE", 10, null, activeWindow(), true);
        UUID tieOlder = createBanner(admin.token(), media, "CATALOG_SIDE", 20, null, activeWindow(), true);
        UUID tieNewer = createBanner(admin.token(), media, "CATALOG_SIDE", 20, null, activeWindow(), true);
        UUID high = createBanner(admin.token(), media, "CATALOG_SIDE", 30, null, activeWindow(), true);
        setCreatedAt(low, base);
        setCreatedAt(tieOlder, base.plus(1, ChronoUnit.HOURS));
        setCreatedAt(tieNewer, base.plus(2, ChronoUnit.HOURS));
        setCreatedAt(high, base.plus(3, ChronoUnit.HOURS));

        UUID inactive = createBanner(admin.token(), media, "CATALOG_SIDE", 1, null, activeWindow(), false);
        UUID future = createBanner(admin.token(), media, "CATALOG_SIDE", 1, null, futureWindow(), true);
        UUID expired = createBanner(admin.token(), media, "CATALOG_SIDE", 1, null, expiredWindow(), true);
        UUID capped = createBanner(admin.token(), media, "CATALOG_SIDE", 1, 1, activeWindow(), true);
        UUID softDeleted = createBanner(admin.token(), media, "CATALOG_SIDE", 1, null, activeWindow(), true);
        UUID missingMediaId = media(admin.id(), "missing");
        UUID missingMedia = createBanner(admin.token(), missingMediaId, "CATALOG_SIDE", 1, null,
                activeWindow(), true);
        deleteMediaFile(missingMediaId);
        assertThat(http.get("/api/v1/banners/" + capped + "/click", Map.of()).status()).isEqualTo(302);
        assertThat(http.exchange("DELETE", "/api/v1/admin/banners/" + softDeleted, bearer(admin.token()),
                null).status()).isEqualTo(204);

        JsonNode side = okGet("/api/v1/banners?slot=CATALOG_SIDE");
        assertThat(ids(side)).containsExactly(low.toString(), tieNewer.toString(), tieOlder.toString());
        assertThat(ids(side)).doesNotContain(inactive.toString(), future.toString(), expired.toString(),
                capped.toString(), softDeleted.toString(), missingMedia.toString(), high.toString());
        assertThat(okGet("/api/v1/banners?slot=CATALOG_SIDE").size()).isEqualTo(3);

        assertThat(http.post("/api/v1/banners/" + missingMedia + "/impression", "{}", Map.of()).status())
                .isEqualTo(404);
        assertThat(http.get("/api/v1/banners/" + missingMedia + "/click", Map.of()).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("AC-127: stale versions conflict, admin lists paginate and unknown banners are 404")
    void optimisticVersionAndAdminList() {
        Registered admin = admin();
        UUID media = media(admin.id(), "version");
        UUID id = createBanner(admin.token(), media, "HOME_HERO", 10, null, activeWindow(), true);

        Response stale = http.exchange("PUT", "/api/v1/admin/banners/" + id,
                jsonHeaders(admin.token()),
                json(banner(media, "HOME_HERO", 10, null, activeWindow(), true, TARGET,
                        "An updated alt text", 99)));
        assertThat(stale.status()).as(stale.body()).isEqualTo(409);
        assertThat(code(stale)).isEqualTo("MARKETPLACE_VERSION_CONFLICT");

        Response updated = http.exchange("PUT", "/api/v1/admin/banners/" + id,
                jsonHeaders(admin.token()),
                json(banner(media, "HOME_HERO", 10, null, activeWindow(), true, TARGET,
                        "An updated alt text", 0)));
        assertThat(updated.status()).as(updated.body()).isEqualTo(200);
        assertThat(json(updated).get("version").asInt()).isEqualTo(1);
        assertThat(json(updated).get("altText").asText()).isEqualTo("An updated alt text");

        JsonNode page = okGet("/api/v1/admin/banners?page=0&size=1", admin.token());
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("size").asInt()).isEqualTo(1);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
        Response invalid = get("/api/v1/admin/banners?active=maybe", admin.token());
        assertThat(invalid.status()).as(invalid.body()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_INVALID_FILTER");
        assertThat(get("/api/v1/admin/banners?page=-1", admin.token()).status()).isEqualTo(400);
        assertThat(get("/api/v1/admin/banners/" + id, null).status()).isEqualTo(401);
    }

    private void assertValidation(String token, Map<String, Object> body, String field) {
        Response response = post("/api/v1/admin/banners", body, token);
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(code(response)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(json(response).get("errors").toString()).contains(field);
    }

    private void assertInvalidFilter(String token, UUID id, String query) {
        Response response = get("/api/v1/admin/banners/" + id + "/stats?" + query, token);
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(code(response)).isEqualTo("MARKETPLACE_INVALID_FILTER");
    }

    private void assertForbidden(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_FORBIDDEN");
    }

    private Map<String, Object> stat(UUID id, LocalDate date) {
        return jdbc.queryForMap("""
                SELECT impressions, clicks FROM banner_daily_stat WHERE banner_id = ?::uuid AND stat_date = ?
                """, id.toString(), java.sql.Date.valueOf(date));
    }

    private void setCreatedAt(UUID id, Instant instant) {
        jdbc.update("UPDATE banner SET created_at = ? WHERE id = ?::uuid", Timestamp.from(instant),
                id.toString());
    }

    private void deleteMediaFile(UUID mediaId) {
        String path = jdbc.queryForObject("SELECT storage_path FROM media_upload WHERE id = ?::uuid",
                String.class, mediaId.toString());
        try {
            Files.deleteIfExists(MEDIA_ROOT.resolve(path));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not delete test media", ex);
        }
    }

    private UUID createBanner(String token, UUID mediaId, String slot, int priority, Integer maxClicks,
            Window window, boolean active) {
        Response response = create(token, banner(mediaId, slot, priority, maxClicks, window, active,
                TARGET, "A campaign banner image"));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return UUID.fromString(json(response).get("id").asText());
    }

    private Response create(String token, Map<String, Object> body) {
        return post("/api/v1/admin/banners", body, token);
    }

    private Map<String, Object> banner(UUID mediaId, String slot, int priority, Integer maxClicks,
            Window window, boolean active, String target, String altText) {
        return banner(mediaId, slot, priority, maxClicks, window, active, target, altText, null);
    }

    private Map<String, Object> banner(UUID mediaId, String slot, int priority, Integer maxClicks,
            Window window, boolean active, String target, String altText, Integer version) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "Winter sale");
        body.put("mediaId", mediaId);
        body.put("altText", altText);
        body.put("targetUrl", target);
        body.put("slot", slot);
        body.put("startsAt", window.startsAt());
        body.put("endsAt", window.endsAt());
        body.put("active", active);
        body.put("priority", priority);
        body.put("maxClicks", maxClicks);
        if (version != null) {
            body.put("version", version);
        }
        return body;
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

    private Response get(String path, String token) {
        return token == null ? http.get(path, Map.of()) : http.get(path, bearer(token));
    }

    private JsonNode adminBanner(String token, UUID id) {
        JsonNode page = okGet("/api/v1/admin/banners?page=0&size=100", token);
        for (JsonNode item : page.get("content")) {
            if (item.get("id").asText().equals(id.toString())) {
                return item;
            }
        }
        throw new AssertionError("Banner " + id + " not found in admin list");
    }

    private JsonNode okGet(String path) {
        Response response = http.get(path, Map.of());
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return json(response);
    }

    private JsonNode okGet(String path, String token) {
        Response response = get(path, token);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return json(response);
    }

    private Response post(String path, Object body, String token) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (token != null) {
            headers.put("Authorization", "Bearer " + token);
        }
        headers.put("Content-Type", "application/json");
        return http.post(path, json(body), headers);
    }

    private static List<String> ids(JsonNode array) {
        return java.util.stream.StreamSupport.stream(array.spliterator(), false)
                .map(node -> node.get("id").asText()).toList();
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

    private static Map<String, String> jsonHeaders(String token) {
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
    }

    private static Window activeWindow() {
        Instant now = Instant.now();
        return new Window(now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.DAYS));
    }

    private static Window futureWindow() {
        Instant now = Instant.now();
        return new Window(now.plus(1, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS));
    }

    private static Window expiredWindow() {
        Instant now = Instant.now();
        return new Window(now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
    }

    private static Path createMediaRoot() {
        try {
            return Files.createTempDirectory("marketplace-banner-media-");
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media root", ex);
        }
    }

    private record Registered(UUID id, String email, String token) {
    }

    private record Window(Instant startsAt, Instant endsAt) {
    }
}
