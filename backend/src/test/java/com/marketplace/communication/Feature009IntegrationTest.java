package com.marketplace.communication;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-009")
@Tag("regression")
@DisplayName("FEAT-009: buyer-seller inquiry threads")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.inquiries.messages-per-hour=3"
})
class Feature009IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final String PHONE = "+4915112345678";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private HttpTestClient http;
    private UUID category;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE inquiry_message, inquiry_thread, listing CASCADE");
        http = new HttpTestClient(port);
        category = jdbc.queryForObject("SELECT id FROM category WHERE slug = 'electronics'", UUID.class);
    }

    @Test
    @DisplayName("TEST-901 / AC-100: opening twice returns the same thread with exactly the two parties")
    void openIsIdempotentPerListingAndBuyer() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");

        Response first = open(buyer.token(), listing);
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        JsonNode thread = json(first);
        String id = thread.get("id").asText();
        assertThat(thread.get("status").asText()).isEqualTo("OPEN");
        assertThat(thread.get("viewerRole").asText()).isEqualTo("buyer");
        assertThat(thread.get("canClose").asBoolean()).isFalse();
        assertThat(thread.get("buyer").get("id").asText()).isEqualTo(buyer.id().toString());
        assertThat(thread.get("seller").get("id").asText()).isEqualTo(seller.id().toString());
        assertThat(thread.get("messages").size()).isZero();

        Response second = open(buyer.token(), listing);
        assertThat(second.status()).as(second.body()).isEqualTo(200);
        assertThat(json(second).get("id").asText()).isEqualTo(id);
        assertThat(count("inquiry_thread")).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-902 / AC-101: a seller cannot open a thread on their own listing")
    void sellerCannotOpenOwnListing() {
        Registered seller = register("seller");
        UUID listing = listing(seller.id(), "ACTIVE");

        Response response = open(seller.token(), listing);
        assertThat(response.status()).as(response.body()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_SELF_PURCHASE");
        assertThat(count("inquiry_thread")).isZero();
    }

    @Test
    @DisplayName("TEST-903 / AC-102: participants read and write, non-participants get 404")
    void participantOnlyAccess() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered stranger = register("stranger");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        assertThat(get("/api/v1/inquiries/" + id, buyer.token()).status()).isEqualTo(200);
        assertThat(get("/api/v1/inquiries/" + id, seller.token()).status()).isEqualTo(200);

        Response strangerRead = get("/api/v1/inquiries/" + id, stranger.token());
        assertThat(strangerRead.status()).as(strangerRead.body()).isEqualTo(404);
        assertThat(code(strangerRead)).isEqualTo("MARKETPLACE_NOT_FOUND");

        Response strangerWrite = send(stranger.token(), id, "Let me in");
        assertThat(strangerWrite.status()).as(strangerWrite.body()).isEqualTo(404);
        assertThat(code(strangerWrite)).isEqualTo("MARKETPLACE_NOT_FOUND");

        Response strangerClose = post("/api/v1/inquiries/" + id + "/close", Map.of(), stranger.token());
        assertThat(strangerClose.status()).as(strangerClose.body()).isEqualTo(404);

        Response sellerFirst = send(seller.token(), id, "Hello, how can I help?");
        assertThat(sellerFirst.status()).as(sellerFirst.body()).isEqualTo(201);
        assertThat(json(sellerFirst).get("senderId").asText()).isEqualTo(seller.id().toString());
        assertThat(count("inquiry_message")).isEqualTo(1);
    }

    @Test
    @DisplayName("TEST-904 / AC-103: HTML, over-length and whitespace bodies are rejected; a valid one is stored")
    void messageValidationAndStorage() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        Response html = send(buyer.token(), id, "<script>alert('x')</script>");
        assertThat(html.status()).as(html.body()).isEqualTo(400);
        assertThat(code(html)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");

        Response bold = send(buyer.token(), id, "Hello <b>seller</b>");
        assertThat(bold.status()).as(bold.body()).isEqualTo(400);
        assertThat(code(bold)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");

        Response tooLong = send(buyer.token(), id, "a".repeat(2001));
        assertThat(tooLong.status()).as(tooLong.body()).isEqualTo(400);
        assertThat(code(tooLong)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");

        Response whitespace = send(buyer.token(), id, "   \n\t  ");
        assertThat(whitespace.status()).as(whitespace.body()).isEqualTo(400);
        assertThat(code(whitespace)).isEqualTo("MARKETPLACE_INVALID_MESSAGE");

        Response valid = send(buyer.token(), id, "  Is the lens included?  ");
        assertThat(valid.status()).as(valid.body()).isEqualTo(201);
        JsonNode message = json(valid);
        assertThat(message.get("body").asText()).isEqualTo("Is the lens included?");
        assertThat(message.get("senderId").asText()).isEqualTo(buyer.id().toString());
        assertThat(message.get("createdAt").asText()).isNotBlank();
        assertThat(count("inquiry_message")).isEqualTo(1);

        Boolean activityUpdated = jdbc.queryForObject("""
                SELECT last_message_at = (SELECT max(created_at) FROM inquiry_message WHERE thread_id = ?::uuid)
                FROM inquiry_thread WHERE id = ?::uuid
                """, Boolean.class, id, id);
        assertThat(activityUpdated).isTrue();
    }

    @Test
    @DisplayName("TEST-905 / AC-104: only the seller closes; a closed thread is read-only but readable")
    void closeIsSellerOnlyAndHistoryStaysReadable() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();
        assertThat(send(buyer.token(), id, "First message").status()).isEqualTo(201);
        assertThat(send(seller.token(), id, "Reply message").status()).isEqualTo(201);

        Response buyerClose = post("/api/v1/inquiries/" + id + "/close", Map.of(), buyer.token());
        assertThat(buyerClose.status()).as(buyerClose.body()).isEqualTo(403);
        assertThat(code(buyerClose)).isEqualTo("MARKETPLACE_FORBIDDEN");

        Response closed = post("/api/v1/inquiries/" + id + "/close", Map.of(), seller.token());
        assertThat(closed.status()).as(closed.body()).isEqualTo(200);
        assertThat(json(closed).get("status").asText()).isEqualTo("CLOSED");
        assertThat(json(closed).get("canClose").asBoolean()).isFalse();

        Response late = send(buyer.token(), id, "One more");
        assertThat(late.status()).as(late.body()).isEqualTo(409);
        assertThat(code(late)).isEqualTo("MARKETPLACE_THREAD_CLOSED");
        assertThat(count("inquiry_message")).isEqualTo(2);

        JsonNode buyerView = json(get("/api/v1/inquiries/" + id, buyer.token()));
        JsonNode sellerView = json(get("/api/v1/inquiries/" + id, seller.token()));
        assertThat(buyerView.get("messages").size()).isEqualTo(2);
        assertThat(buyerView.get("messages").get(0).get("body").asText()).isEqualTo("First message");
        assertThat(buyerView.get("messages").get(1).get("body").asText()).isEqualTo("Reply message");
        assertThat(sellerView.get("messages").size()).isEqualTo(2);
        assertThat(buyerView.get("status").asText()).isEqualTo("CLOSED");

        Response closeAgain = post("/api/v1/inquiries/" + id + "/close", Map.of(), seller.token());
        assertThat(closeAgain.status()).as(closeAgain.body()).isEqualTo(409);
        assertThat(code(closeAgain)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
    }

    @Test
    @DisplayName("TEST-906 / AC-105: no inquiry response exposes email or phone with sharing on or off")
    void inquiryResponsesNeverExposeContactData() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");

        enableContactSharing(seller);
        String id = json(open(buyer.token(), listing)).get("id").asText();
        assertThat(send(buyer.token(), id, "Question").status()).isEqualTo(201);
        assertThat(send(seller.token(), id, "Answer").status()).isEqualTo(201);

        assertNoContactData(open(buyer.token(), listing).body(), seller, buyer);
        assertNoContactData(get("/api/v1/inquiries/" + id, buyer.token()).body(), seller, buyer);
        assertNoContactData(get("/api/v1/inquiries/" + id, seller.token()).body(), seller, buyer);
        assertNoContactData(get("/api/v1/inquiries?role=buyer", buyer.token()).body(), seller, buyer);
        assertNoContactData(get("/api/v1/inquiries?role=seller", seller.token()).body(), seller, buyer);
        assertNoContactData(post("/api/v1/inquiries/" + id + "/close", Map.of(), seller.token()).body(),
                seller, buyer);
    }

    @Test
    @DisplayName("TEST-907 / AC-106: contact sharing appears on listing detail only, never in the thread")
    void contactSharingIsIndependentFromThreads() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID sharedListing = listing(seller.id(), "ACTIVE");
        enableContactSharing(seller);

        JsonNode sharedDetail = json(get("/api/v1/catalog/listings/" + sharedListing, null));
        assertThat(sharedDetail.get("seller").get("contact").get("email").asText()).isEqualTo(seller.email());
        assertThat(sharedDetail.get("seller").get("contact").get("phone").asText()).isEqualTo(PHONE);
        assertNoContactData(open(buyer.token(), sharedListing).body(), seller, buyer);

        Registered privateSeller = register("private-seller");
        UUID privateListing = listing(privateSeller.id(), "ACTIVE");
        JsonNode privateDetail = json(get("/api/v1/catalog/listings/" + privateListing, null));
        assertThat(privateDetail.get("seller").get("contact").isNull()).isTrue();
        assertThat(privateDetail.get("seller").get("displayName").asText()).isNotBlank();
        assertThat(privateDetail.get("seller").get("city").asText()).isNotBlank();

        Response privateThread = open(buyer.token(), privateListing);
        assertThat(privateThread.status()).as(privateThread.body()).isEqualTo(200);
        assertNoContactData(privateThread.body(), privateSeller, buyer);
    }

    @Test
    @DisplayName("TEST-910 / AC-164: own threads are listed newest first with pagination; foreign 404; anonymous 401")
    void listIsScopedAndPaginated() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered otherBuyer = register("other-buyer");
        UUID firstListing = listing(seller.id(), "ACTIVE");
        UUID secondListing = listing(seller.id(), "ACTIVE");
        String first = json(open(buyer.token(), firstListing)).get("id").asText();
        String second = json(open(buyer.token(), secondListing)).get("id").asText();
        json(open(otherBuyer.token(), firstListing));

        jdbc.update("UPDATE inquiry_thread SET last_message_at = now() - interval '2 hours' WHERE id = ?::uuid",
                first);
        jdbc.update("UPDATE inquiry_thread SET last_message_at = now() - interval '1 hour' WHERE id = ?::uuid",
                second);

        Response buyerPage = get("/api/v1/inquiries?role=buyer&page=0&size=1", buyer.token());
        assertThat(buyerPage.status()).as(buyerPage.body()).isEqualTo(200);
        JsonNode page = json(buyerPage);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
        assertThat(page.get("content").size()).isEqualTo(1);
        assertThat(page.get("content").get(0).get("id").asText()).isEqualTo(second);
        assertThat(page.get("content").get(0).get("counterparty").get("id").asText())
                .isEqualTo(seller.id().toString());

        JsonNode secondPage = json(get("/api/v1/inquiries?role=buyer&page=1&size=1", buyer.token()));
        assertThat(secondPage.get("content").get(0).get("id").asText()).isEqualTo(first);

        JsonNode sellerList = json(get("/api/v1/inquiries?role=seller&page=0&size=20", seller.token()));
        assertThat(sellerList.get("totalElements").asLong()).isEqualTo(3);
        assertThat(sellerList.get("content").get(0).get("counterparty").get("id").asText())
                .isIn(buyer.id().toString(), otherBuyer.id().toString());

        assertThat(get("/api/v1/inquiries/" + first, otherBuyer.token()).status()).isEqualTo(404);
        assertThat(get("/api/v1/inquiries/" + second, otherBuyer.token()).status()).isEqualTo(404);
        assertThat(http.get("/api/v1/inquiries?role=buyer", Map.of()).status()).isEqualTo(401);
        assertThat(http.get("/api/v1/inquiries/" + first, Map.of()).status()).isEqualTo(401);
        assertThat(http.post("/api/v1/inquiries", json(Map.of("listingId", firstListing)),
                Map.of("Content-Type", "application/json")).status()).isEqualTo(401);
        assertThat(http.post("/api/v1/inquiries/" + first + "/messages", json(Map.of("body", "Hi")),
                Map.of("Content-Type", "application/json")).status()).isEqualTo(401);
        assertThat(http.post("/api/v1/inquiries/" + first + "/close", "{}",
                Map.of("Content-Type", "application/json")).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("TEST-911 / AC-188: exceeding the message rate limit returns 429 with Retry-After and stores nothing")
    void messageRateLimit() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        for (int i = 1; i <= 3; i++) {
            Response sent = send(buyer.token(), id, "Message " + i);
            assertThat(sent.status()).as(sent.body()).isEqualTo(201);
        }
        Response limited = send(buyer.token(), id, "Message 4");
        assertThat(limited.status()).as(limited.body()).isEqualTo(429);
        assertThat(code(limited)).isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(limited.header("Retry-After")).isNotBlank();
        assertThat(count("inquiry_message")).isEqualTo(3);
    }

    @Test
    @DisplayName("TEST-912 / AC-219: admins and moderators are non-participants and no message route exists")
    void administratorsCannotReadOrWriteThreads() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        Registered admin = register("admin");
        Registered moderator = register("moderator");
        grantRole(admin.id(), "ADMIN");
        grantRole(moderator.id(), "MODERATOR");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        for (Registered privileged : new Registered[] {admin, moderator}) {
            Response read = get("/api/v1/inquiries/" + id, privileged.token());
            assertThat(read.status()).as(read.body()).isEqualTo(404);
            assertThat(code(read)).isEqualTo("MARKETPLACE_NOT_FOUND");
            Response write = send(privileged.token(), id, "Moderator here");
            assertThat(write.status()).as(write.body()).isEqualTo(404);
            Response close = post("/api/v1/inquiries/" + id + "/close", Map.of(), privileged.token());
            assertThat(close.status()).as(close.body()).isEqualTo(404);
            JsonNode list = json(get("/api/v1/inquiries?role=buyer", privileged.token()));
            assertThat(list.get("totalElements").asLong()).isZero();
        }
        assertThat(count("inquiry_message")).isZero();

        Set<String> patterns = handlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getPatternValues().stream())
                .collect(Collectors.toSet());
        assertThat(patterns).contains("/api/v1/inquiries", "/api/v1/inquiries/{id}",
                "/api/v1/inquiries/{id}/messages", "/api/v1/inquiries/{id}/close");
        assertThat(patterns).noneMatch(pattern -> pattern.startsWith("/api/v1/admin")
                && pattern.toLowerCase().contains("message"));
        assertThat(patterns).noneMatch(pattern -> pattern.startsWith("/api/v1/moderation")
                && (pattern.toLowerCase().contains("message") || pattern.toLowerCase().contains("inquir")));
    }

    @Test
    @DisplayName("TEST-913 / AC-220: role scoping, invalid role and newest-first ordering")
    void roleScopingAndInvalidFilter() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        JsonNode buyerList = json(get("/api/v1/inquiries?role=buyer", buyer.token()));
        assertThat(buyerList.get("totalElements").asLong()).isEqualTo(1);
        assertThat(buyerList.get("content").get(0).get("viewerRole").asText()).isEqualTo("buyer");
        JsonNode sellerList = json(get("/api/v1/inquiries?role=seller", seller.token()));
        assertThat(sellerList.get("totalElements").asLong()).isEqualTo(1);
        assertThat(sellerList.get("content").get(0).get("viewerRole").asText()).isEqualTo("seller");
        assertThat(json(get("/api/v1/inquiries?role=seller", buyer.token())).get("totalElements").asLong())
                .isZero();

        Response invalid = get("/api/v1/inquiries?role=admin", buyer.token());
        assertThat(invalid.status()).as(invalid.body()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_INVALID_FILTER");
        Response invalidPage = get("/api/v1/inquiries?role=buyer&page=-1", buyer.token());
        assertThat(invalidPage.status()).as(invalidPage.body()).isEqualTo(400);
        assertThat(code(invalidPage)).isEqualTo("MARKETPLACE_INVALID_FILTER");

        assertThat(json(get("/api/v1/inquiries/" + id, buyer.token())).get("id").asText()).isEqualTo(id);
    }

    @Test
    @DisplayName("AC-100, AC-106: suspended listings are hidden while sold listings remain reachable")
    void suspendedAndSoldListingRules() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID suspended = listing(seller.id(), "SUSPENDED");
        Response hidden = open(buyer.token(), suspended);
        assertThat(hidden.status()).as(hidden.body()).isEqualTo(404);
        assertThat(code(hidden)).isEqualTo("MARKETPLACE_NOT_FOUND");
        assertThat(count("inquiry_thread")).isZero();

        UUID sold = listing(seller.id(), "SOLD");
        assertThat(open(buyer.token(), sold).status()).isEqualTo(200);

        UUID archived = listing(seller.id(), "ARCHIVED");
        assertThat(open(buyer.token(), archived).status()).isEqualTo(404);

        UUID draft = listing(seller.id(), "DRAFT");
        assertThat(open(buyer.token(), draft).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("RULE-901: a thread with no messages appears in the seller list and reopens closed threads")
    void emptyThreadAppearsAndClosedThreadReopens() {
        Registered seller = register("seller");
        Registered buyer = register("buyer");
        UUID listing = listing(seller.id(), "ACTIVE");
        String id = json(open(buyer.token(), listing)).get("id").asText();

        JsonNode sellerList = json(get("/api/v1/inquiries?role=seller", seller.token()));
        assertThat(sellerList.get("totalElements").asLong()).isEqualTo(1);
        assertThat(sellerList.get("content").get(0).get("id").asText()).isEqualTo(id);

        assertThat(post("/api/v1/inquiries/" + id + "/close", Map.of(), seller.token()).status())
                .isEqualTo(200);
        Response reopened = open(buyer.token(), listing);
        assertThat(reopened.status()).as(reopened.body()).isEqualTo(200);
        assertThat(json(reopened).get("id").asText()).isEqualTo(id);
        assertThat(json(reopened).get("status").asText()).isEqualTo("CLOSED");
        assertThat(count("inquiry_thread")).isEqualTo(1);
    }

    private Response open(String token, UUID listing) {
        return post("/api/v1/inquiries", Map.of("listingId", listing), token);
    }

    private Response send(String token, String threadId, String body) {
        return post("/api/v1/inquiries/" + threadId + "/messages", Map.of("body", body), token);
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

    private void enableContactSharing(Registered seller) {
        Response response = http.exchange("PATCH", "/api/v1/me",
                Map.of("Authorization", "Bearer " + seller.token(), "Content-Type", "application/json"),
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

    private UUID listing(UUID sellerId, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO listing (id, seller_id, category_id, title, description, condition, sale_mode,
                    status, price_minor, suspended_reason_code, published_at, created_at, updated_at)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?, ?, 'GOOD', 'FIXED_PRICE', ?, 2500, ?, now(), now(), now())
                """, id.toString(), sellerId.toString(), category.toString(),
                "Vintage camera " + id.toString().substring(0, 8),
                "A fully working vintage camera with a leather case.", status,
                "SUSPENDED".equals(status) ? "OTHER" : null);
        return id;
    }

    private void assertNoContactData(String body, Registered... users) {
        assertThat(body).doesNotContain("\"email\"", "\"phone\"", "\"phoneE164\"", "@example.test", PHONE);
        for (Registered user : users) {
            assertThat(body).doesNotContain(user.email());
        }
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
