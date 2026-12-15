package com.marketplace.selling;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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

@Tag("feature-005")
@Tag("regression")
@DisplayName("FEAT-005: upload rate limit over HTTP")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.media.uploads-per-hour=1"
})
class Feature005RateLimitIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final Path MEDIA_ROOT = createMediaRoot();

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
        registry.add("marketplace.media.gc-initial-delay-ms", () -> "86400000");
        registry.add("marketplace.media.gc-interval-ms", () -> "86400000");
    }

    @BeforeEach
    void setUp() {
        http = new HttpTestClient(port);
    }

    @Test
    @DisplayName("AC-178: the second upload returns 429 with Retry-After and writes no row or object")
    void secondUpload_isRateLimited() throws IOException {
        Registered seller = register();
        Response first = upload(seller.token());
        assertThat(first.status()).as(first.body()).isEqualTo(201);

        Response second = upload(seller.token());
        assertThat(second.status()).isEqualTo(429);
        assertThat(second.header("Retry-After")).isNotBlank();
        assertThat(objectMapper.readTree(second.body()).get("code").asText())
                .isEqualTo("MARKETPLACE_RATE_LIMITED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM media_upload WHERE owner_id = ?::uuid",
                Integer.class, seller.id())).isEqualTo(1);
        try (Stream<Path> files = Files.walk(MEDIA_ROOT)) {
            assertThat(files.filter(Files::isRegularFile).count()).isEqualTo(1);
        }
    }

    private Response upload(String token) {
        return http.multipart("/api/v1/media/uploads", Map.of("Authorization", "Bearer " + token),
                Map.of("purpose", "LISTING"), "file", "photo.png", "image/png", png());
    }

    private Registered register() {
        String email = "limit-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", "Limit Seller");
        body.put("acceptedTerms", true);
        body.put("acceptedPrivacy", true);
        body.put("marketingOptIn", false);
        body.put("termsVersion", "2026-01-01");
        body.put("privacyVersion", "2026-01-01");
        Response response = http.post("/api/v1/auth/register", objectMapper.writeValueAsString(body),
                Map.of("Content-Type", "application/json"));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode json = objectMapper.readTree(response.body());
        return new Registered(json.get("user").get("id").asText(), json.get("accessToken").asText());
    }

    private static byte[] png() {
        try {
            BufferedImage image = new BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create PNG", ex);
        }
    }

    private static Path createMediaRoot() {
        try {
            return Files.createTempDirectory("marketplace-feat005-limit-");
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media root", ex);
        }
    }

    private record Registered(String id, String token) {
    }
}
