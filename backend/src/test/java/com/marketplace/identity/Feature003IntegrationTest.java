package com.marketplace.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.identity.domain.SecureTokens;
import com.marketplace.identity.infrastructure.MailStub;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.sql.Timestamp;
import java.time.Instant;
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

@Tag("feature-003")
@Tag("regression")
@DisplayName("FEAT-003: identity, sessions and contact-sharing consent")
@TestPropertySource(properties = "marketplace.auth.rate-limit-enabled=false")
class Feature003IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MailStub mail;

    private HttpTestClient http;

    @BeforeEach
    void setUp() {
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("AC-020, AC-021: registration returns a safe user, grants SELLER and sets a hardened cookie")
    void registration_succeedsWithSellerRoleAndHardenedCookie() {
        Registered registered = register(uniqueEmail());

        assertThat(registered.response().status()).isEqualTo(201);
        JsonNode user = registered.body().get("user");
        assertThat(user.get("email").asText()).isEqualTo(registered.email());
        assertThat(objectMapper.convertValue(user.get("roles"), java.util.List.class))
                .containsExactlyInAnyOrder("USER", "SELLER");
        assertThat(user.has("password")).isFalse();
        assertThat(user.has("passwordHash")).isFalse();
        assertThat(registered.response().body()).doesNotContain(PASSWORD);
        String passwordHash = jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?::uuid", String.class, registered.id());
        assertThat(passwordHash).startsWith("$argon2");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM app_user WHERE id = ?::uuid", String.class, registered.id()))
                .isEqualTo("ACTIVE");
        String cookie = registered.response().header("Set-Cookie");
        assertThat(cookie).contains("marketplace_refresh=", "HttpOnly", "SameSite=Lax",
                "Path=/api/v1/auth", "Secure");
        assertThat(registered.accessToken().split("\\.")).hasSize(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM consent_record WHERE user_id = ?::uuid",
                Integer.class, user.get("id").asText())).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-021, AC-170: duplicate email is case-insensitive and returns 409")
    void registration_rejectsDuplicateEmailIgnoringCase() {
        Registered registered = register(uniqueEmail());

        Response duplicate = post("/api/v1/auth/register", registrationBody(registered.email().toUpperCase(),
                PASSWORD));

        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(code(duplicate)).isEqualTo("MARKETPLACE_EMAIL_TAKEN");
    }

    @Test
    @DisplayName("AC-022, AC-168: password policy and mandatory consent errors are stable codes")
    void registration_enforcesPasswordPolicyAndConsent() {
        Map<String, Object> shortPassword = registrationBody(uniqueEmail(), "Short1!");
        assertThat(code(post("/api/v1/auth/register", shortPassword))).isEqualTo("MARKETPLACE_WEAK_PASSWORD");

        Map<String, Object> twoClasses = registrationBody(uniqueEmail(), "onlylowercaseletters");
        assertThat(code(post("/api/v1/auth/register", twoClasses))).isEqualTo("MARKETPLACE_WEAK_PASSWORD");

        String email = uniqueEmail();
        Map<String, Object> localPart = registrationBody(email, email.split("@")[0]);
        assertThat(code(post("/api/v1/auth/register", localPart))).isEqualTo("MARKETPLACE_WEAK_PASSWORD");

        Map<String, Object> common = registrationBody(uniqueEmail(), "PolniyPizdec0211");
        assertThat(code(post("/api/v1/auth/register", common))).isEqualTo("MARKETPLACE_WEAK_PASSWORD");

        Map<String, Object> commonVariant = registrationBody(uniqueEmail(), "Password12345!");
        assertThat(code(post("/api/v1/auth/register", commonVariant)))
                .isEqualTo("MARKETPLACE_WEAK_PASSWORD");

        Map<String, Object> noConsent = registrationBody(uniqueEmail(), PASSWORD);
        noConsent.put("acceptedTerms", false);
        Response missing = post("/api/v1/auth/register", noConsent);
        assertThat(missing.status()).isEqualTo(400);
        assertThat(code(missing)).isEqualTo("MARKETPLACE_CONSENT_REQUIRED");
    }

    @Test
    @DisplayName("AC-024, AC-307: login, unknown-user and wrong-password responses do not enumerate accounts")
    void login_succeedsAndFailuresDoNotEnumerate() {
        Registered registered = register(uniqueEmail());

        Response success = post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD));
        assertThat(success.status()).isEqualTo(200);
        assertThat(objectMapper.readTree(success.body()).get("expiresInSeconds").asInt()).isEqualTo(900);
        assertThat(success.header("Set-Cookie")).contains("marketplace_refresh=");

        Response wrongPassword = post("/api/v1/auth/login", loginBody(registered.email(), "Wrong-Password-9!"));
        Response unknown = post("/api/v1/auth/login", loginBody(uniqueEmail(), "Wrong-Password-9!"));
        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(code(wrongPassword)).isEqualTo("MARKETPLACE_INVALID_CREDENTIALS");
        assertThat(code(unknown)).isEqualTo(code(wrongPassword));
        assertThat(wrongPassword.body()).doesNotContain(registered.email());
    }

    @Test
    @DisplayName("AC-024: five failed logins lock the account even when the next password is correct")
    void login_locksAfterFiveFailures() {
        Registered registered = register(uniqueEmail());
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(post("/api/v1/auth/login", loginBody(registered.email(), "Wrong-Password-9!")).status())
                    .isEqualTo(401);
        }

        Response locked = post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD));

        assertThat(locked.status()).isEqualTo(423);
        assertThat(code(locked)).isEqualTo("MARKETPLACE_ACCOUNT_LOCKED");
    }

    @Test
    @DisplayName("AC-024: the lockout window runs from the last failure, not from the current time")
    void login_lockoutBoundaryUsesLastFailure() {
        Registered registered = register(uniqueEmail());
        jdbc.update("DELETE FROM login_attempt WHERE user_id = ?::uuid", registered.id());
        String emailHash = SecureTokens.sha256Hex(registered.email());
        for (int minutesAgo : new int[] {16, 13, 10, 7, 4}) {
            jdbc.update("""
                    INSERT INTO login_attempt (user_id, email_hash, ip_hash, success, attempted_at)
                    VALUES (?::uuid, ?, 'test-ip', false, ?)
                    """, registered.id(), emailHash,
                    Timestamp.from(Instant.now().minusSeconds(minutesAgo * 60L)));
        }

        Response locked = post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD));

        assertThat(locked.status()).isEqualTo(423);
        assertThat(code(locked)).isEqualTo("MARKETPLACE_ACCOUNT_LOCKED");
    }

    @Test
    @DisplayName("AC-025: refresh rotates the cookie and a reused token revokes the family")
    void refresh_rotatesAndDetectsReuse() {
        Registered registered = register(uniqueEmail());
        String original = registered.cookie();

        Response first = postWithCookie("/api/v1/auth/refresh", original);
        assertThat(first.status()).isEqualTo(200);
        String rotated = cookie(first);
        assertThat(rotated).isNotEqualTo(original);

        Response reuse = postWithCookie("/api/v1/auth/refresh", original);
        assertThat(reuse.status()).isEqualTo(401);
        assertThat(code(reuse)).isEqualTo("MARKETPLACE_INVALID_REFRESH_TOKEN");

        Response afterFamilyRevocation = postWithCookie("/api/v1/auth/refresh", rotated);
        assertThat(afterFamilyRevocation.status()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-023, AC-026: logout always returns 204, clears the cookie and revokes the family")
    void logout_isIdempotentAndRevokesSessions() {
        Registered registered = register(uniqueEmail());

        Response logout = postWithCookie("/api/v1/auth/logout", registered.cookie());
        assertThat(logout.status()).isEqualTo(204);
        assertThat(logout.header("Set-Cookie")).contains("Max-Age=0", "marketplace_refresh=");

        Response refresh = postWithCookie("/api/v1/auth/refresh", registered.cookie());
        assertThat(refresh.status()).isEqualTo(401);

        assertThat(post("/api/v1/auth/logout", Map.of()).status()).isEqualTo(204);
    }

    @Test
    @DisplayName("AC-027: password reset is uniform, single-use, revokes sessions and rotates the password")
    void passwordReset_isUniformAndSingleUse() {
        Registered registered = register(uniqueEmail());
        Response login = post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD));
        String otherSession = cookie(login);

        int beforeUnknown = jdbc.queryForObject("SELECT count(*) FROM password_reset_token", Integer.class);
        Response unknown = post("/api/v1/auth/password-reset/request", Map.of("email", uniqueEmail()));
        int afterUnknown = jdbc.queryForObject("SELECT count(*) FROM password_reset_token", Integer.class);
        Response known = post("/api/v1/auth/password-reset/request", Map.of("email", registered.email()));
        assertThat(known.status()).isEqualTo(202);
        assertThat(unknown.status()).isEqualTo(202);
        assertThat(known.body()).isEqualTo(unknown.body());
        assertThat(known.body()).doesNotContain(registered.email());
        assertThat(afterUnknown).isEqualTo(beforeUnknown);

        String token = mail.lastToken();
        assertThat(token).isNotBlank();
        String newPassword = "New-Correct-Horse-7!";
        Response confirm = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", token, "newPassword", newPassword));
        assertThat(confirm.status()).isEqualTo(204);

        assertThat(post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD)).status()).isEqualTo(401);
        assertThat(post("/api/v1/auth/login", loginBody(registered.email(), newPassword)).status()).isEqualTo(200);
        assertThat(postWithCookie("/api/v1/auth/refresh", otherSession).status()).isEqualTo(401);

        Response reuse = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", token, "newPassword", "Another-Password-8!"));
        assertThat(reuse.status()).isEqualTo(400);
        assertThat(code(reuse)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
    }

    @Test
    @DisplayName("AC-027: a successful reset invalidates other outstanding reset tokens")
    void passwordReset_invalidatesOtherOutstandingTokens() {
        Registered registered = register(uniqueEmail());
        post("/api/v1/auth/password-reset/request", Map.of("email", registered.email()));
        String first = mail.lastToken();
        post("/api/v1/auth/password-reset/request", Map.of("email", registered.email()));
        String second = mail.lastToken();
        assertThat(first).isNotBlank();
        assertThat(second).isNotBlank().isNotEqualTo(first);

        Response confirm = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", first, "newPassword", "New-Correct-Horse-7!"));
        assertThat(confirm.status()).isEqualTo(204);
        Response stale = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", second, "newPassword", "Another-Password-8!"));
        assertThat(stale.status()).isEqualTo(400);
        assertThat(code(stale)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
    }

    @Test
    @DisplayName("AC-027: an expired reset token is rejected")
    void passwordReset_rejectsExpiredToken() {
        Registered registered = register(uniqueEmail());
        post("/api/v1/auth/password-reset/request", Map.of("email", registered.email()));
        jdbc.update("UPDATE password_reset_token SET expires_at = now() - interval '1 minute'");

        Response response = post("/api/v1/auth/password-reset/confirm",
                Map.of("token", mail.lastToken(), "newPassword", "Another-Password-8!"));

        assertThat(response.status()).isEqualTo(400);
    }

    @Test
    @DisplayName("AC-028, AC-206: profile updates are owner-scoped and consent changes are evidenced")
    void profile_updatesAndConsentSwitch() {
        Registered registered = register(uniqueEmail());
        Map<String, String> auth = bearer(registered.accessToken());

        Response profile = http.get("/api/v1/me", auth);
        assertThat(profile.status()).isEqualTo(200);
        assertThat(profile.body()).doesNotContain(registered.email(), "+491701234567", "passwordHash");
        assertThat(profile.body()).contains("USER", "SELLER");

        Response updated = http.exchange("PATCH", "/api/v1/me", jsonAuth(auth),
                json(Map.of("displayName", "New Name", "city", "Berlin")));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body()).contains("New Name", "Berlin");

        Response invalid = http.exchange("PATCH", "/api/v1/me", jsonAuth(auth), json(Map.of("displayName", " ")));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(http.get("/api/v1/me", auth).body()).contains("New Name");

        Response enabled = http.exchange("PATCH", "/api/v1/me", jsonAuth(auth),
                json(Map.of("contactSharingEnabled", true)));
        assertThat(enabled.status()).isEqualTo(200);
        assertThat(enabled.body()).contains("contactSharingEnabled\":true", "CONTACT_SHARING",
                registered.email(), "+491701234567");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_log WHERE actor_id = ?::uuid AND action = 'CONTACT_SHARING_ENABLED'
                """, Integer.class, registered.id())).isEqualTo(1);

        Response disabled = http.exchange("PATCH", "/api/v1/me", jsonAuth(auth),
                json(Map.of("contactSharingEnabled", false)));
        assertThat(disabled.status()).isEqualTo(200);
        assertThat(disabled.body()).contains("contactSharingEnabled\":false");
        assertThat(disabled.body()).doesNotContain(registered.email(), "+491701234567");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM consent_record WHERE user_id = ?::uuid AND consent_type = 'CONTACT_SHARING'
                  AND revoked_at IS NOT NULL
                """, Integer.class, registered.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-028: changing only the phone does not reset the contact-sharing switch")
    void profile_phoneOnlyPatchKeepsConsent() {
        Registered registered = register(uniqueEmail());
        Map<String, String> auth = bearer(registered.accessToken());
        http.exchange("PATCH", "/api/v1/me", jsonAuth(auth), json(Map.of("contactSharingEnabled", true)));

        Response response = http.exchange("PATCH", "/api/v1/me", jsonAuth(auth),
                json(Map.of("phone", "+491701234567")));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).contains("\"contactSharingEnabled\":true", "+491701234567");
    }

    @Test
    @DisplayName("AC-028: password change requires the current password and revokes sessions")
    void passwordChange_revokesSessions() {
        Registered registered = register(uniqueEmail());
        Map<String, String> auth = bearer(registered.accessToken());
        String newPassword = "Changed-Correct-Horse-8!";

        Response wrong = http.exchange("PUT", "/api/v1/me/password", jsonAuth(auth),
                json(Map.of("currentPassword", "Wrong-Password-9!", "newPassword", newPassword)));
        assertThat(wrong.status()).isEqualTo(401);

        Response changed = http.exchange("PUT", "/api/v1/me/password", jsonAuth(auth),
                json(Map.of("currentPassword", PASSWORD, "newPassword", newPassword)));
        assertThat(changed.status()).isEqualTo(204);

        assertThat(postWithCookie("/api/v1/auth/refresh", registered.cookie()).status()).isEqualTo(401);
        assertThat(post("/api/v1/auth/login", loginBody(registered.email(), PASSWORD)).status()).isEqualTo(401);
        assertThat(post("/api/v1/auth/login", loginBody(registered.email(), newPassword)).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-205: malformed bearer tokens return a uniform 401 problem")
    void malformedBearer_returns401Problem() {
        for (String token : new String[] {"a.b.@@@", "a.b.c", "a.b.%%%%"}) {
            Response response = http.get("/api/v1/me", Map.of("Authorization", "Bearer " + token));
            assertThat(response.status()).isEqualTo(401);
            assertThat(response.contentType()).startsWith("application/problem+json");
            assertThat(code(response)).isEqualTo("MARKETPLACE_UNAUTHENTICATED");
        }
    }

    @Test
    @DisplayName("AC-171, AC-029: suspended and pending-deletion accounts are gated by status")
    void status_gatesLoginAndBearerAccess() {
        Registered suspended = register(uniqueEmail());
        jdbc.update("UPDATE app_user SET status = 'SUSPENDED' WHERE id = ?::uuid", suspended.id());
        Response suspendedLogin = post("/api/v1/auth/login", loginBody(suspended.email(), PASSWORD));
        assertThat(suspendedLogin.status()).isEqualTo(403);
        assertThat(code(suspendedLogin)).isEqualTo("MARKETPLACE_ACCOUNT_SUSPENDED");
        Response suspendedMe = http.get("/api/v1/me", bearer(suspended.accessToken()));
        assertThat(suspendedMe.status()).isEqualTo(403);
        Response suspendedRefresh = postWithCookie("/api/v1/auth/refresh", suspended.cookie());
        assertThat(suspendedRefresh.status()).isEqualTo(403);
        assertThat(code(suspendedRefresh)).isEqualTo("MARKETPLACE_ACCOUNT_SUSPENDED");

        Registered pending = register(uniqueEmail());
        jdbc.update("UPDATE app_user SET status = 'PENDING_DELETION' WHERE id = ?::uuid", pending.id());
        Response pendingLogin = post("/api/v1/auth/login", loginBody(pending.email(), PASSWORD));
        assertThat(pendingLogin.status()).isEqualTo(200);
        JsonNode pendingBody = objectMapper.readTree(pendingLogin.body());
        String pendingToken = pendingBody.get("accessToken").asText();
        String pendingCookie = cookie(pendingLogin);
        Response pendingMe = http.get("/api/v1/me", bearer(pendingToken));
        assertThat(pendingMe.status()).isEqualTo(403);
        assertThat(pendingMe.body()).contains("PENDING_DELETION");
        assertThat(postWithCookie("/api/v1/auth/refresh", pendingCookie).status()).isEqualTo(403);
        Response cancelled = http.post("/api/v1/me/privacy/erasure/cancel", "{}", bearer(pendingToken));
        assertThat(cancelled.status()).isEqualTo(200);
        assertThat(cancelled.body()).contains("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?::uuid",
                String.class, pending.id())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'ERASURE_CANCELLED' "
                + "AND actor_id = ?::uuid", Integer.class, pending.id())).isEqualTo(1);
        assertThat(http.get("/api/v1/me", bearer(pendingToken)).status()).isEqualTo(401);
        assertThat(postWithCookie("/api/v1/auth/refresh", pendingCookie).status()).isEqualTo(401);
        Response afterCancelLogin = post("/api/v1/auth/login", loginBody(pending.email(), PASSWORD));
        assertThat(afterCancelLogin.status()).isEqualTo(200);
        String afterCancelToken = objectMapper.readTree(afterCancelLogin.body()).get("accessToken").asText();
        assertThat(http.get("/api/v1/me", bearer(afterCancelToken)).status()).isEqualTo(200);
        assertThat(postWithCookie("/api/v1/auth/logout", pendingCookie).status()).isEqualTo(204);

        Registered deleted = register(uniqueEmail());
        jdbc.update("""
                UPDATE app_user SET status = 'DELETED', email = 'deleted+' || id || '@invalid',
                    display_name = 'Deleted user', password_hash = NULL, phone_e164 = NULL, city = NULL,
                    contact_sharing_enabled = false, anonymized_at = now()
                 WHERE id = ?::uuid
                """, deleted.id());
        assertThat(post("/api/v1/auth/login", loginBody(deleted.email(), PASSWORD)).status()).isEqualTo(401);
        assertThat(http.get("/api/v1/me", bearer(deleted.accessToken())).status()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-023: refresh and logout reject a foreign Origin")
    void refresh_rejectsForeignOrigin() {
        Response response = http.post("/api/v1/auth/refresh", "",
                Map.of("Origin", "https://evil.example"));

        assertThat(response.status()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_FORBIDDEN");
    }

    @Test
    @DisplayName("AC-023: refresh accepts the request's own origin behind the proxy")
    void refresh_acceptsSameOriginAndForwardedHost() {
        Registered registered = register(uniqueEmail());
        Map<String, String> sameOrigin = Map.of(
                "Origin", "http://localhost:" + port,
                "Cookie", registered.cookie());
        assertThat(http.post("/api/v1/auth/refresh", "", sameOrigin).status()).isEqualTo(200);

        Registered forwarded = register(uniqueEmail());
        Map<String, String> forwardedOrigin = Map.of(
                "Origin", "https://work-1.example.test",
                "X-Forwarded-Host", "work-1.example.test",
                "X-Forwarded-Proto", "https",
                "Cookie", forwarded.cookie());
        assertThat(http.post("/api/v1/auth/refresh", "", forwardedOrigin).status()).isEqualTo(200);
    }

    private Registered register(String email) {
        Response response = post("/api/v1/auth/register", registrationBody(email, PASSWORD));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode body = objectMapper.readTree(response.body());
        return new Registered(email, body.get("user").get("id").asText(), body.get("accessToken").asText(),
                cookie(response), response, body);
    }

    private Map<String, Object> registrationBody(String email, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        body.put("displayName", "Test Seller");
        body.put("phone", "+491701234567");
        body.put("city", "Berlin");
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("marketingOptIn", false);
        body.put("termsVersion", "2026-01-01");
        body.put("privacyVersion", "2026-01-01");
        return body;
    }

    private Map<String, Object> loginBody(String email, String password) {
        return Map.of("email", email, "password", password);
    }

    private Response post(String path, Object body) {
        return http.post(path, json(body), Map.of("Content-Type", "application/json"));
    }

    private Response postWithCookie(String path, String cookie) {
        return http.post(path, "", Map.of("Cookie", cookie, "Content-Type", "application/json"));
    }

    private Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    private static Map<String, String> jsonAuth(Map<String, String> auth) {
        Map<String, String> headers = new LinkedHashMap<>(auth);
        headers.put("Content-Type", "application/json");
        return headers;
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private String code(Response response) {
        return objectMapper.readTree(response.body()).get("code").asText();
    }

    private static String cookie(Response response) {
        String header = response.header("Set-Cookie");
        assertThat(header).isNotNull();
        return header.split(";", 2)[0];
    }

    private static String uniqueEmail() {
        return "seller-" + UUID.randomUUID() + "@example.test";
    }

    private record Registered(String email, String id, String accessToken, String cookie, Response response,
            JsonNode body) {
    }
}
