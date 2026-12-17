package com.marketplace.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.ArrayList;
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
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-014")
@Tag("regression")
@DisplayName("FEAT-014: listing comments")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false"
})
class Feature014IntegrationTest extends AbstractIntegrationTest {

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
        jdbc.execute("TRUNCATE TABLE listing_comment, moderation_action, audit_log, report, bid, auction, "
                + "listing CASCADE");
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("TEST-1401 / AC-154: a valid comment is stored, returned first and counted")
    void validCommentIsStoredAndListedNewestFirst() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");

        Response created = create(buyer.token(), listing, "  Is this still available?  ");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode comment = json(created);
        assertThat(comment.get("body").asText()).isEqualTo("Is this still available?");
        assertThat(comment.get("author").get("displayName").asText()).isEqualTo("Test buyer");
        assertThat(comment.get("createdAt").asText()).isNotBlank();
        assertThat(comment.get("editedAt").isNull()).isTrue();
        assertThat(comment.get("version").asInt()).isZero();
        assertThat(comment.get("canEdit").asBoolean()).isTrue();
        assertThat(comment.get("canDelete").asBoolean()).isTrue();

        JsonNode page = json(get("/api/v1/catalog/listings/" + listing + "/comments", null));
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("content").get(0).get("id").asText())
                .isEqualTo(comment.get("id").asText());

        Response second = create(buyer.token(), listing, "Second comment");
        assertThat(second.status()).as(second.body()).isEqualTo(201);
        JsonNode newest = json(get("/api/v1/catalog/listings/" + listing + "/comments?page=0&size=1", null));
        assertThat(newest.get("totalElements").asLong()).isEqualTo(2);
        assertThat(newest.get("totalPages").asInt()).isEqualTo(2);
        assertThat(newest.get("content").get(0).get("id").asText())
                .isEqualTo(json(second).get("id").asText());

        JsonNode detail = json(get("/api/v1/catalog/listings/" + listing, null));
        assertThat(detail.get("commentCount").asInt()).isEqualTo(2);
        assertThat(detail.get("comments").size()).isEqualTo(2);
        assertThat(detail.get("comments").get(0).get("id").asText())
                .isEqualTo(json(second).get("id").asText());
        assertThat(detail.get("comments").get(0).get("author").get("displayName").asText())
                .isEqualTo("Test buyer");

        String token = listing.toString().substring(0, 8);
        JsonNode cards = json(get("/api/v1/catalog/listings?query=" + token, null));
        JsonNode card = findCard(cards, listing);
        assertThat(card.get("commentCount").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("TEST-1402 / AC-155: empty, whitespace, over-length and HTML bodies are rejected")
    void invalidBodiesAreRejected() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");

        List<String> invalid = new ArrayList<>();
        invalid.add("");
        invalid.add("   \n\t ");
        invalid.add("a".repeat(1001));
        invalid.add("<b>bold</b>");
        invalid.add("<script>alert(1)</script>");
        for (String body : invalid) {
            Response response = create(buyer.token(), listing, body);
            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(code(response)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");
        }
        assertThat(count("listing_comment")).isZero();

        Response boundary = create(buyer.token(), listing, "a".repeat(1000));
        assertThat(boundary.status()).as(boundary.body()).isEqualTo(201);
    }

    @Test
    @DisplayName("TEST-1403 / AC-156, AC-232: author soft delete hides the row, keeps it and is idempotent")
    void authorDeleteIsSoftAndIdempotent() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");
        String commentId = json(create(buyer.token(), listing, "Please delete me")).get("id").asText();

        Response deleted = deleteComment(buyer.token(), commentId);
        assertThat(deleted.status()).as(deleted.body()).isEqualTo(204);
        assertThat(json(get("/api/v1/catalog/listings/" + listing + "/comments", null))
                .get("totalElements").asLong()).isZero();
        assertThat(json(get("/api/v1/catalog/listings/" + listing, null))
                .get("comments").size()).isZero();
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT body, deleted_at, deleted_by FROM listing_comment WHERE id = ?::uuid
                """, commentId);
        assertThat(row.get("body")).isEqualTo("Please delete me");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("deleted_by").toString()).isEqualTo(buyer.id().toString());

        Response again = deleteComment(buyer.token(), commentId);
        assertThat(again.status()).as(again.body()).isEqualTo(204);
        assertThat(count("listing_comment")).isEqualTo(1);

        String sellersComment = json(create(seller.token(), listing, "Seller comment")).get("id").asText();
        Response foreign = deleteComment(buyer.token(), sellersComment);
        assertThat(foreign.status()).as(foreign.body()).isEqualTo(403);
        assertThat(code(foreign)).isEqualTo("MARKETPLACE_NOT_OWNER");
        assertThat(json(get("/api/v1/catalog/listings/" + listing + "/comments", null))
                .get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-1404 / AC-157: moderator delete hides the comment and writes action plus audit")
    void moderatorDeleteIsAudited() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered moderator = register("moderator");
        grantRole(moderator.id(), "MODERATOR");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");
        String commentId = json(create(buyer.token(), listing, "Abusive comment")).get("id").asText();

        Response deleted = moderationDelete(moderator.token(), commentId, "OFFENSIVE", "Insulting");
        assertThat(deleted.status()).as(deleted.body()).isEqualTo(200);
        assertThat(json(deleted).get("commentId").asText()).isEqualTo(commentId);
        assertThat(json(deleted).get("deletedAt").asText()).isNotBlank();
        assertThat(json(get("/api/v1/catalog/listings/" + listing + "/comments", null))
                .get("totalElements").asLong()).isZero();

        Map<String, Object> action = jdbc.queryForMap("""
                SELECT action, target_type, reason_code FROM moderation_action
                WHERE target_id = ?::uuid
                """, commentId);
        assertThat(action.get("action")).isEqualTo("DELETE_COMMENT");
        assertThat(action.get("target_type")).isEqualTo("COMMENT");
        assertThat(action.get("reason_code")).isEqualTo("OFFENSIVE");
        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT action, target_type, reason_code, metadata::text AS metadata FROM audit_log
                WHERE target_type = 'COMMENT' AND target_id = ?::uuid
                """, commentId);
        assertThat(audit.get("action")).isEqualTo("DELETE_COMMENT");
        assertThat(audit.get("reason_code")).isEqualTo("OFFENSIVE");
        assertThat(audit.get("metadata").toString()).contains("Insulting", listing.toString());

        Response already = moderationDelete(moderator.token(), commentId, "OFFENSIVE", null);
        assertThat(already.status()).as(already.body()).isEqualTo(409);
        assertThat(code(already)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");

        String another = json(create(buyer.token(), listing, "Second comment")).get("id").asText();
        Response missingReason = moderationDelete(moderator.token(), another, null, null);
        assertThat(missingReason.status()).as(missingReason.body()).isEqualTo(400);
        assertThat(code(missingReason)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");

        Response forbidden = moderationDelete(buyer.token(), another, "SPAM", null);
        assertThat(forbidden.status()).as(forbidden.body()).isEqualTo(403);
        assertThat(code(forbidden)).isEqualTo("MARKETPLACE_FORBIDDEN");

        String own = json(create(moderator.token(), listing, "Moderator comment")).get("id").asText();
        Response self = moderationDelete(moderator.token(), own, "SPAM", null);
        assertThat(self.status()).as(self.body()).isEqualTo(403);
        assertThat(code(self)).isEqualTo("MARKETPLACE_SELF_MODERATION");

        Response unknown = moderationDelete(moderator.token(), UUID.randomUUID().toString(), "SPAM", null);
        assertThat(unknown.status()).as(unknown.body()).isEqualTo(404);
    }

    @Test
    @DisplayName("TEST-1405 / AC-158: only ACTIVE, SOLD and EXPIRED listings expose comments")
    void listingVisibilityControlsComments() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");

        for (String status : List.of("DRAFT", "SUSPENDED", "ARCHIVED")) {
            UUID listing = listing(seller.id(), status, "Hidden " + status);
            Response read = get("/api/v1/catalog/listings/" + listing + "/comments", null);
            assertThat(read.status()).as(read.body()).isEqualTo(404);
            assertThat(code(read)).isEqualTo("MARKETPLACE_NOT_FOUND");
            Response write = create(buyer.token(), listing, "Can I comment?");
            assertThat(write.status()).as(write.body()).isEqualTo(404);
        }
        assertThat(count("listing_comment")).isZero();

        for (String status : List.of("ACTIVE", "SOLD", "EXPIRED")) {
            UUID listing = listing(seller.id(), status, "Visible " + status);
            Response write = create(buyer.token(), listing, "Comment on " + status);
            assertThat(write.status()).as(write.body()).isEqualTo(201);
            JsonNode page = json(get("/api/v1/catalog/listings/" + listing + "/comments", null));
            assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        }

        UUID draft = listing(seller.id(), "DRAFT", "Owner draft");
        JsonNode ownerDetail = json(get("/api/v1/catalog/listings/" + draft, seller.token()));
        assertThat(ownerDetail.get("commentCount").asInt()).isZero();
        assertThat(ownerDetail.get("comments").size()).isZero();

        assertThat(get("/api/v1/catalog/listings/" + UUID.randomUUID() + "/comments", null).status())
                .isEqualTo(404);
        assertThat(get("/api/v1/catalog/listings/" + UUID.randomUUID() + "/comments?page=-1", null)
                .status()).isEqualTo(400);
        assertThat(get("/api/v1/catalog/listings/" + UUID.randomUUID() + "/comments?size=abc", null)
                .status()).isEqualTo(400);
    }

    @Test
    @DisplayName("TEST-1406 / AC-159: the 21st comment in an hour is rejected and not stored")
    void commentRateLimit() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");

        for (int i = 1; i <= 20; i++) {
            Response posted = create(buyer.token(), listing, "Comment " + i);
            assertThat(posted.status()).as(posted.body()).isEqualTo(201);
        }
        Response limited = create(buyer.token(), listing, "Comment 21");
        assertThat(limited.status()).as(limited.body()).isEqualTo(429);
        assertThat(code(limited)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(limited.header("Retry-After")).isNotBlank();
        assertThat(count("listing_comment")).isEqualTo(20);
    }

    @Test
    @DisplayName("TEST-1408 / AC-196: author edits within 15 minutes with version and state rules")
    void authorEditRules() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered other = register("other");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");
        String commentId = json(create(buyer.token(), listing, "Original body")).get("id").asText();

        Response edited = edit(buyer.token(), commentId, "Edited body", 0);
        assertThat(edited.status()).as(edited.body()).isEqualTo(200);
        assertThat(json(edited).get("body").asText()).isEqualTo("Edited body");
        assertThat(json(edited).get("editedAt").asText()).isNotBlank();
        assertThat(json(edited).get("version").asInt()).isEqualTo(1);
        JsonNode listed = json(get("/api/v1/catalog/listings/" + listing + "/comments", null));
        assertThat(listed.get("content").get(0).get("editedAt").asText()).isNotBlank();

        Response stale = edit(buyer.token(), commentId, "Stale edit", 0);
        assertThat(stale.status()).as(stale.body()).isEqualTo(409);
        assertThat(code(stale)).isEqualTo("MARKETPLACE_VERSION_CONFLICT");

        Response notOwner = edit(other.token(), commentId, "Hijack", 1);
        assertThat(notOwner.status()).as(notOwner.body()).isEqualTo(403);
        assertThat(code(notOwner)).isEqualTo("MARKETPLACE_NOT_OWNER");

        Response invalid = edit(buyer.token(), commentId, "<b>bad</b>", 1);
        assertThat(invalid.status()).as(invalid.body()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");
        assertThat(jdbc.queryForObject("SELECT body FROM listing_comment WHERE id = ?::uuid",
                String.class, commentId)).isEqualTo("Edited body");

        String deletedId = json(create(buyer.token(), listing, "Delete then edit")).get("id").asText();
        assertThat(deleteComment(buyer.token(), deletedId).status()).isEqualTo(204);
        Response editDeleted = edit(buyer.token(), deletedId, "Too late", 0);
        assertThat(editDeleted.status()).as(editDeleted.body()).isEqualTo(409);
        assertThat(code(editDeleted)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");

        String lateId = json(create(buyer.token(), listing, "Late edit")).get("id").asText();
        jdbc.update("UPDATE listing_comment SET created_at = now() - interval '16 minutes' "
                + "WHERE id = ?::uuid", lateId);
        Response late = edit(buyer.token(), lateId, "Way too late", 0);
        assertThat(late.status()).as(late.body()).isEqualTo(409);
        assertThat(code(late)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
        assertThat(jdbc.queryForObject("SELECT body FROM listing_comment WHERE id = ?::uuid",
                String.class, lateId)).isEqualTo("Late edit");
    }

    @Test
    @DisplayName("TEST-1410 / AC-231: public comment payloads never expose email, phone or user ids")
    void publicPayloadsHaveNoPersonalData() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");

        Response created = create(buyer.token(), listing, "Is this still available?");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String commentId = json(created).get("id").asText();

        String listBody = get("/api/v1/catalog/listings/" + listing + "/comments", null).body();
        String editBody = edit(buyer.token(), commentId, "Still interested", 0).body();

        for (String payload : List.of(created.body(), listBody, editBody)) {
            assertThat(payload).doesNotContain("\"email\"", "\"phone\"", "\"phoneE164\"",
                    buyer.email(), seller.email(), PHONE, buyer.id().toString(), seller.id().toString());
            JsonNode root = objectMapper.readTree(payload);
            JsonNode comment = root.has("content") ? root.get("content").get(0) : root;
            assertThat(fieldNames(comment)).containsExactlyInAnyOrder("id", "body", "author",
                    "createdAt", "editedAt", "version", "canEdit", "canDelete");
            assertThat(fieldNames(comment.get("author"))).containsExactly("displayName");
        }

        JsonNode preview = json(get("/api/v1/catalog/listings/" + listing, null)).get("comments");
        assertThat(preview.size()).isEqualTo(1);
        assertThat(fieldNames(preview.get(0))).containsExactlyInAnyOrder("id", "body", "author",
                "createdAt", "editedAt", "version", "canEdit", "canDelete");
        assertThat(fieldNames(preview.get(0).get("author"))).containsExactly("displayName");
        assertThat(objectMapper.writeValueAsString(preview)).doesNotContain("\"email\"", "\"phone\"",
                "\"phoneE164\"", buyer.email(), seller.email(), PHONE, buyer.id().toString(),
                seller.id().toString());
    }

    @Test
    @DisplayName("TEST-1411 / AC-232: suspended users post nothing and anonymous writes are rejected")
    void suspendedUserAndAnonymousRules() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE", "Vintage camera");

        Response anonymous = http.post("/api/v1/listings/" + listing + "/comments",
                json(Map.of("body", "Anonymous comment")),
                Map.of("Content-Type", "application/json"));
        assertThat(anonymous.status()).as(anonymous.body()).isEqualTo(401);
        assertThat(count("listing_comment")).isZero();

        jdbc.update("UPDATE app_user SET status = 'SUSPENDED' WHERE id = ?::uuid", buyer.id().toString());
        Response suspended = create(buyer.token(), listing, "Suspended comment");
        assertThat(suspended.status()).as(suspended.body()).isEqualTo(403);
        assertThat(code(suspended)).isEqualTo("MARKETPLACE_ACCOUNT_SUSPENDED");
        assertThat(count("listing_comment")).isZero();
    }

    private Response create(String token, UUID listing, String body) {
        return post("/api/v1/listings/" + listing + "/comments", Map.of("body", body), token);
    }

    private Response edit(String token, String commentId, String body, int version) {
        return http.exchange("PATCH", "/api/v1/comments/" + commentId,
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json"),
                json(Map.of("body", body, "version", version)));
    }

    private Response deleteComment(String token, String commentId) {
        return http.exchange("DELETE", "/api/v1/comments/" + commentId,
                Map.of("Authorization", "Bearer " + token), null);
    }

    private Response moderationDelete(String token, String commentId, String reasonCode, String notes) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reasonCode", reasonCode);
        body.put("notes", notes);
        return post("/api/v1/moderation/comments/" + commentId + "/delete", body, token);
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

    private UUID listing(UUID sellerId, String status, String title) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, suspended_reason_code, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'FIXED_PRICE', ?, 2500, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                title + " " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", status,
                "SUSPENDED".equals(status) ? "OTHER" : null);
        return id;
    }

    private JsonNode findCard(JsonNode page, UUID listingId) {
        for (JsonNode card : page.get("content")) {
            if (card.get("id").asText().equals(listingId.toString())) {
                return card;
            }
        }
        throw new AssertionError("Listing card not found: " + listingId);
    }

    private static List<String> fieldNames(JsonNode node) {
        return new ArrayList<>(node.propertyNames());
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

    private record Registered(UUID id, String email, String token) {
    }
}
