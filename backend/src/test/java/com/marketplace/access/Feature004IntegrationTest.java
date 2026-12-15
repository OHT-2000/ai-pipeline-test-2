package com.marketplace.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marketplace.access.application.AdminUserService;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.platform.domain.Result;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-004")
@Tag("regression")
@DisplayName("FEAT-004: RBAC, roles and administration")
@TestPropertySource(properties = "marketplace.auth.rate-limit-enabled=false")
@Import(Feature004IntegrationTest.ProbeConfiguration.class)
class Feature004IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AdminUserService adminUsers;

    private HttpTestClient http;

    @BeforeEach
    void setUp() {
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("AC-030: a new user has USER+SELLER and cannot list admin users")
    void newUser_hasSellerRoleAndAdminIsForbidden() {
        Registered user = register("new-user");

        assertThat(user.roles()).contains("USER", "SELLER");
        Response response = get("/api/v1/admin/users", user.token());

        assertThat(response.status()).isEqualTo(403);
        assertThat(code(response)).isEqualTo("MARKETPLACE_FORBIDDEN");
    }

    @Test
    @DisplayName("AC-031: a grant takes effect without re-login through the role cache")
    void grantModerator_isEffectiveWithoutRelogin() {
        Registered admin = admin("grant-admin");
        Registered target = register("grant-target");
        assertThat(get("/api/v1/test/moderator-probe", target.token()).status()).isEqualTo(403);

        Response grant = post("/api/v1/admin/users/" + target.id() + "/roles", Map.of("role", "MODERATOR"),
                admin.token());

        assertThat(grant.status()).isEqualTo(200);
        assertThat(objectMapper.readTree(grant.body()).get("roles").toString()).contains("MODERATOR");
        assertThat(get("/api/v1/test/moderator-probe", target.token()).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-032: a moderator cannot grant roles and nothing is written")
    void moderator_cannotGrant() {
        Registered admin = admin("moderator-admin");
        Registered moderator = register("moderator-actor");
        grantDirect(admin, moderator, "MODERATOR");
        Registered target = register("moderator-target");

        Response response = post("/api/v1/admin/users/" + target.id() + "/roles", Map.of("role", "ADMIN"),
                moderator.token());

        assertThat(response.status()).isEqualTo(403);
        assertThat(count("SELECT count(*) FROM user_role WHERE user_id = ?::uuid AND role = 'ADMIN'",
                target.id())).isZero();
        assertThat(count("""
                SELECT count(*) FROM audit_log
                WHERE target_id = ?::uuid AND action IN ('ROLE_GRANTED','ROLE_REVOKED')
                """, target.id())).isZero();
    }

    @Test
    @DisplayName("AC-033, AC-207: an admin cannot change their own role")
    void selfRoleChange_isForbidden() {
        Registered admin = admin("self-admin");

        Response revoke = delete("/api/v1/admin/users/" + admin.id() + "/roles/ADMIN", admin.token());
        Response grant = post("/api/v1/admin/users/" + admin.id() + "/roles", Map.of("role", "MODERATOR"),
                admin.token());

        assertThat(revoke.status()).isEqualTo(403);
        assertThat(code(revoke)).isEqualTo("MARKETPLACE_SELF_ROLE_CHANGE");
        assertThat(grant.status()).isEqualTo(403);
        assertThat(code(grant)).isEqualTo("MARKETPLACE_SELF_ROLE_CHANGE");
        assertThat(count("SELECT count(*) FROM user_role WHERE user_id = ?::uuid AND role = 'ADMIN'",
                admin.id())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_log WHERE target_id = ?::uuid", admin.id())).isZero();
    }

    @Test
    @DisplayName("AC-034: the last active admin cannot be revoked")
    void lastAdmin_cannotBeRevoked() {
        Registered actor = admin("last-actor");
        Registered target = admin("last-target");
        List<UUID> otherAdmins = jdbc.queryForList(
                "SELECT user_id FROM user_role WHERE role = 'ADMIN' AND user_id <> ?::uuid", UUID.class,
                target.id());
        for (UUID id : otherAdmins) {
            jdbc.update("DELETE FROM user_role WHERE user_id = ? AND role = 'ADMIN'", id);
        }
        try {
            assertThat(count("""
                    SELECT count(*) FROM app_user u JOIN user_role r ON r.user_id = u.id
                    WHERE r.role = 'ADMIN' AND u.status = 'ACTIVE'
                    """)).isEqualTo(1);
            CurrentUser activeActor = new CurrentUser(UUID.fromString(actor.id()), actor.email(),
                    "Last Actor", List.of("USER", "ADMIN"), AccountStatus.ACTIVE);

            Result<?> result = adminUsers.revoke(activeActor, UUID.fromString(target.id()), "ADMIN", "test");

            assertThat(result.isOk()).isFalse();
            assertThat(result.failure().orElseThrow().code().name()).isEqualTo("MARKETPLACE_LAST_ADMIN");
            assertThat(count("SELECT count(*) FROM user_role WHERE user_id = ?::uuid AND role = 'ADMIN'",
                    target.id())).isEqualTo(1);
        } finally {
            for (UUID id : otherAdmins) {
                jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN') ON CONFLICT DO NOTHING",
                        id);
            }
        }
    }

    @Test
    @DisplayName("AC-035: each real grant and revoke writes one immutable audit row")
    void roleChanges_writeOneImmutableAuditRow() {
        Registered admin = admin("audit-admin");
        Registered target = register("audit-target");

        assertThat(post("/api/v1/admin/users/" + target.id() + "/roles", Map.of("role", "MODERATOR"),
                admin.token()).status()).isEqualTo(200);
        assertThat(post("/api/v1/admin/users/" + target.id() + "/roles", Map.of("role", "MODERATOR"),
                admin.token()).status()).isEqualTo(200);
        assertThat(delete("/api/v1/admin/users/" + target.id() + "/roles/MODERATOR", admin.token()).status())
                .isEqualTo(200);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, action, metadata FROM audit_log WHERE target_id = ?::uuid ORDER BY id", target.id());
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("action")).isEqualTo("ROLE_GRANTED");
        assertThat(rows.get(1).get("action")).isEqualTo("ROLE_REVOKED");
        assertThat(String.valueOf(rows.get(0).get("metadata"))).contains("MODERATOR");
        long auditId = ((Number) rows.get(0).get("id")).longValue();
        assertThatThrownBy(() -> jdbc.update("UPDATE audit_log SET action = 'X' WHERE id = ?", auditId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_log WHERE id = ?", auditId))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    @DisplayName("AC-173: category CRUD, duplicate slug and delete-in-use")
    void categories_crudAndInUseRule() {
        Registered admin = admin("category-admin");
        String slug = "cat-" + UUID.randomUUID().toString().substring(0, 8);

        Response created = post("/api/v1/admin/categories",
                Map.of("slug", slug, "name", "Category " + slug, "sortOrder", 5), admin.token());
        assertThat(created.status()).isEqualTo(201);
        JsonNode category = objectMapper.readTree(created.body());
        String id = category.get("id").asText();

        Response duplicate = post("/api/v1/admin/categories",
                Map.of("slug", slug, "name", "Duplicate", "sortOrder", 6), admin.token());
        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(code(duplicate)).isEqualTo("MARKETPLACE_CATEGORY_EXISTS");

        Response updated = put("/api/v1/admin/categories/" + id,
                Map.of("name", "Renamed", "sortOrder", 9, "active", false), admin.token());
        assertThat(updated.status()).isEqualTo(200);
        assertThat(objectMapper.readTree(updated.body()).get("active").asBoolean()).isFalse();

        boolean listingTableExisted = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT to_regclass('public.listing') IS NOT NULL", Boolean.class));
        if (!listingTableExisted) {
            jdbc.execute("""
                    CREATE TABLE listing (
                        id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                        seller_id uuid NOT NULL,
                        category_id uuid NOT NULL,
                        title text NOT NULL,
                        description text NOT NULL,
                        condition text NOT NULL,
                        sale_mode text NOT NULL
                    )
                    """);
        }
        try {
            jdbc.update("""
                    INSERT INTO listing (seller_id, category_id, title, description, condition, sale_mode)
                    VALUES (?::uuid, ?::uuid, 'Category test',
                            'A listing used to test category deletion.', 'GOOD', 'FIXED_PRICE')
                    """, admin.id(), id);
            Response inUse = delete("/api/v1/admin/categories/" + id, admin.token());
            assertThat(inUse.status()).isEqualTo(409);
            assertThat(code(inUse)).isEqualTo("MARKETPLACE_CATEGORY_IN_USE");
            jdbc.update("DELETE FROM listing WHERE category_id = ?::uuid", id);
        } finally {
            if (!listingTableExisted) {
                jdbc.execute("DROP TABLE IF EXISTS listing");
            }
        }

        assertThat(delete("/api/v1/admin/categories/" + id, admin.token()).status()).isEqualTo(204);
    }

    @Test
    @DisplayName("AC-174: non-admin category calls are forbidden and invalid payloads write nothing")
    void categories_requireAdminAndValidPayload() {
        Registered user = register("category-user");
        Registered admin = admin("category-validation-admin");

        assertThat(get("/api/v1/admin/categories", user.token()).status()).isEqualTo(403);
        int before = count("SELECT count(*) FROM category");
        Response invalid = post("/api/v1/admin/categories",
                Map.of("slug", "Bad Slug", "name", "", "sortOrder", -1), admin.token());
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(count("SELECT count(*) FROM category")).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-176: USER and SELLER cannot be changed through the admin API")
    void implicitRoles_areRejected() {
        Registered admin = admin("implicit-admin");
        Registered target = register("implicit-target");

        for (String role : List.of("USER", "SELLER")) {
            Response response = post("/api/v1/admin/users/" + target.id() + "/roles", Map.of("role", role),
                    admin.token());
            assertThat(response.status()).isEqualTo(400);
            assertThat(code(response)).isEqualTo("MARKETPLACE_INVALID_ROLE");
        }
        assertThat(count("""
                SELECT count(*) FROM audit_log
                WHERE target_id = ?::uuid AND action IN ('ROLE_GRANTED','ROLE_REVOKED')
                """, target.id())).isZero();
    }

    @Test
    @DisplayName("AC-208: filters, pagination and invalid filters")
    void userList_filtersAndValidates() {
        Registered admin = admin("filter-admin");
        Registered alice = register("alice-" + UUID.randomUUID().toString().substring(0, 6), "Alice Filter");
        Registered bob = register("bob-" + UUID.randomUUID().toString().substring(0, 6), "Bob Filter");
        grantDirect(admin, bob, "MODERATOR");

        Response search = get("/api/v1/admin/users?query=" + alice.email(), admin.token());
        assertThat(search.status()).isEqualTo(200);
        JsonNode body = objectMapper.readTree(search.body());
        assertThat(body.get("content")).hasSize(1);
        assertThat(body.get("content").get(0).get("email").asText()).isEqualTo(alice.email());

        Response roleFilter = get("/api/v1/admin/users?role=MODERATOR&query=" + bob.email(), admin.token());
        assertThat(objectMapper.readTree(roleFilter.body()).get("content")).hasSize(1);

        Response statusFilter = get("/api/v1/admin/users?status=ACTIVE&query=" + bob.email(), admin.token());
        assertThat(objectMapper.readTree(statusFilter.body()).get("content")).hasSize(1);
        Response emptyStatusFilter = get("/api/v1/admin/users?status=SUSPENDED&query=" + bob.email(),
                admin.token());
        assertThat(objectMapper.readTree(emptyStatusFilter.body()).get("content")).isEmpty();

        Response page = get("/api/v1/admin/users?page=0&size=1", admin.token());
        assertThat(objectMapper.readTree(page.body()).get("content")).hasSize(1);
        assertThat(objectMapper.readTree(page.body()).get("totalElements").asLong()).isGreaterThan(1);

        assertThat(get("/api/v1/admin/users?role=NOPE", admin.token()).status()).isEqualTo(400);
        assertThat(code(get("/api/v1/admin/users?status=NOPE", admin.token())))
                .isEqualTo("MARKETPLACE_INVALID_FILTER");
    }

    private Registered admin(String prefix) {
        Registered user = register(prefix);
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?::uuid, 'ADMIN')", user.id());
        return user;
    }

    private void grantDirect(Registered actor, Registered target, String role) {
        jdbc.update("INSERT INTO user_role (user_id, role, granted_by) VALUES (?::uuid, ?, ?::uuid)",
                target.id(), role, actor.id());
    }

    private Registered register(String prefix) {
        return register(prefix + "-" + UUID.randomUUID().toString().substring(0, 8), "Test " + prefix);
    }

    private Registered register(String emailPrefix, String displayName) {
        String email = emailPrefix.contains("@") ? emailPrefix : emailPrefix + "@example.test";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", displayName);
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("marketingOptIn", false);
        body.put("termsVersion", "2026-01-01");
        body.put("privacyVersion", "2026-01-01");
        Response response = post("/api/v1/auth/register", body, null);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode json = objectMapper.readTree(response.body());
        JsonNode user = json.get("user");
        return new Registered(email, user.get("id").asText(), json.get("accessToken").asText(),
                user.get("roles").toString());
    }

    private Response get(String path, String token) {
        return http.get(path, bearer(token));
    }

    private Response post(String path, Object body, String token) {
        Map<String, String> headers = token == null ? Map.of("Content-Type", "application/json")
                : jsonAuth(bearer(token));
        return http.post(path, json(body), headers);
    }

    private Response put(String path, Object body, String token) {
        return http.exchange("PUT", path, jsonAuth(bearer(token)), json(body));
    }

    private Response delete(String path, String token) {
        return http.exchange("DELETE", path, bearer(token), null);
    }

    private static Map<String, String> bearer(String token) {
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

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private record Registered(String email, String id, String token, String roles) {
    }

    @TestConfiguration
    static class ProbeConfiguration {
        @Bean
        ModeratorProbe moderatorProbe() {
            return new ModeratorProbe();
        }
    }

    @RestController
    public static class ModeratorProbe {
        @GetMapping("/api/v1/test/moderator-probe")
        @PreAuthorize("hasRole('MODERATOR')")
        public Map<String, Object> probe(@AuthenticationPrincipal CurrentUser user) {
            return Map.of("moderator", true, "userId", user.id().toString());
        }
    }
}
