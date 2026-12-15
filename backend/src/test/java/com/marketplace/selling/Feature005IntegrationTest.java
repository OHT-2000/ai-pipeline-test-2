package com.marketplace.selling;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.identity.application.RoleCache;
import com.marketplace.selling.application.MediaCollector;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.HttpTestClient;
import com.marketplace.support.HttpTestClient.Response;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
@DisplayName("FEAT-005: listing authoring, media and publication")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.media.uploads-per-hour=1000"
})
class Feature005IntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "Correct-Horse-Battery-9!";
    private static final Path MEDIA_ROOT = createMediaRoot();

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MediaCollector mediaCollector;

    @Autowired
    private RoleCache roleCache;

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
    @DisplayName("AC-040, AC-209: a seller creates a valid draft and invalid content writes nothing")
    void createDraft_validatesContent() {
        Registered seller = register("create-seller");
        String category = categoryId();

        Response created = post("/api/v1/listings", fixedBody("Vintage camera", 2500, category), seller.token());
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode listing = json(created);
        assertThat(listing.get("status").asText()).isEqualTo("DRAFT");
        assertThat(listing.get("version").asInt()).isZero();
        assertThat(listing.get("category").get("slug").asText()).isEqualTo("electronics");
        assertThat(listing.get("images")).isEmpty();

        Response invalid = post("/api/v1/listings", fixedBody("x", 2500, category), seller.token());
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(code(invalid)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(count("SELECT count(*) FROM listing WHERE seller_id = ?::uuid", seller.id())).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-045, AC-210: fixed price, auction terms and auction window are validated")
    void createDraft_validatesPricesAndAuctionWindow() {
        Registered seller = register("price-seller");
        String category = categoryId();

        Response price = post("/api/v1/listings", fixedBody("Cheap camera", 0, category), seller.token());
        assertThat(price.status()).isEqualTo(400);
        assertThat(code(price)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response reserve = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, 900, 100,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(reserve.status()).isEqualTo(400);
        assertThat(code(reserve)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response window = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, null, 100,
                        Instant.now().plusSeconds(31L * 24L * 3600L).toString()), seller.token());
        assertThat(window.status()).isEqualTo(400);
        assertThat(code(window)).isEqualTo("MARKETPLACE_INVALID_AUCTION_WINDOW");

        Map<String, Object> belowIncrement = new LinkedHashMap<>();
        belowIncrement.put("title", "Auction camera");
        belowIncrement.put("description", "A fully working item with a detailed and honest description.");
        belowIncrement.put("categoryId", category);
        belowIncrement.put("condition", "GOOD");
        belowIncrement.put("saleMode", "AUCTION");
        belowIncrement.put("auction", Map.of("startPrice", money(1000), "reservePrice", money(2000),
                "buyNowPrice", money(1500), "minimumIncrement", money(100),
                "endsAt", Instant.now().plusSeconds(7200).toString()));
        Response buyNow = post("/api/v1/listings", belowIncrement, seller.token());
        assertThat(buyNow.status()).isEqualTo(400);
        assertThat(code(buyNow)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response increment = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, null, 0,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(increment.status()).isEqualTo(400);
        assertThat(code(increment)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response expensive = post("/api/v1/listings",
                fixedBody("Expensive camera", 100_000_001, category), seller.token());
        assertThat(expensive.status()).isEqualTo(400);
        assertThat(code(expensive)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response highReserve = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, 100_000_001, 100,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(highReserve.status()).isEqualTo(400);
        assertThat(code(highReserve)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response highBuyNow = post("/api/v1/listings",
                auctionBodyWithBuyNow("Auction camera", category, 1000, null, 100, 100_000_001,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(highBuyNow.status()).isEqualTo(400);
        assertThat(code(highBuyNow)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response startPlusIncrement = post("/api/v1/listings",
                auctionBodyWithBuyNow("Auction camera", category, 100_000_000, null, 100_000, 100_100_000,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(startPlusIncrement.status()).isEqualTo(400);
        assertThat(code(startPlusIncrement)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response buyNowBelowIncrement = post("/api/v1/listings",
                auctionBodyWithBuyNow("Auction camera", category, 1000, null, 100, 1050,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(buyNowBelowIncrement.status()).isEqualTo(400);
        assertThat(code(buyNowBelowIncrement)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response highIncrement = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, null, 100_001,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(highIncrement.status()).isEqualTo(400);
        assertThat(code(highIncrement)).isEqualTo("MARKETPLACE_INVALID_PRICE_TERMS");

        Response shortWindow = post("/api/v1/listings",
                auctionBody("Auction camera", category, 1000, null, 100,
                        Instant.now().plusSeconds(1800).toString()), seller.token());
        assertThat(shortWindow.status()).isEqualTo(400);
        assertThat(code(shortWindow)).isEqualTo("MARKETPLACE_INVALID_AUCTION_WINDOW");
        assertThat(count("SELECT count(*) FROM listing WHERE seller_id = ?::uuid", seller.id())).isZero();
    }

    @Test
    @DisplayName("AC-209: invalid condition, sale mode, category and description write no draft")
    void createDraft_rejectsInvalidContentFields() {
        Registered seller = register("invalid-content-seller");
        Map<String, Object> body = fixedBody("Valid title here", 2500, UUID.randomUUID().toString());
        body.put("description", "too short");
        body.put("condition", "BROKEN");
        body.put("saleMode", "BOTH");

        Response response = post("/api/v1/listings", body, seller.token());
        assertThat(response.status()).isEqualTo(400);
        assertThat(code(response)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(json(response).get("errors").toString())
                .contains("description", "categoryId", "condition", "saleMode");
        assertThat(count("SELECT count(*) FROM listing WHERE seller_id = ?::uuid", seller.id())).isZero();

        Response longTitle = post("/api/v1/listings",
                fixedBody("x".repeat(121), 2500, categoryId()), seller.token());
        assertThat(longTitle.status()).isEqualTo(400);
        assertThat(code(longTitle)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");

        Map<String, Object> longDescription = fixedBody("Valid title here", 2500, categoryId());
        longDescription.put("description", "x".repeat(4001));
        Response longDescriptionResponse = post("/api/v1/listings", longDescription, seller.token());
        assertThat(longDescriptionResponse.status()).isEqualTo(400);
        assertThat(code(longDescriptionResponse)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");

        Map<String, Object> missingCategory = fixedBody("Valid title here", 2500, categoryId());
        missingCategory.remove("categoryId");
        Response missingCategoryResponse = post("/api/v1/listings", missingCategory, seller.token());
        assertThat(missingCategoryResponse.status()).isEqualTo(400);
        assertThat(code(missingCategoryResponse)).isEqualTo("MARKETPLACE_VALIDATION_FAILED");
        assertThat(count("SELECT count(*) FROM listing WHERE seller_id = ?::uuid", seller.id())).isZero();
    }

    @Test
    @DisplayName("AC-041, AC-203: a valid image can be attached and published")
    void publish_requiresAndAttachesImage() {
        Registered seller = register("publish-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "Publish camera", category);

        Response uploaded = upload(seller.token(), png(400, 400), "photo.png", "image/png");
        assertThat(uploaded.status()).as(uploaded.body()).isEqualTo(201);
        JsonNode media = json(uploaded);
        String mediaId = media.get("mediaId").asText();
        assertThat(media.get("status").asText()).isEqualTo("READY");
        assertThat(media.get("storagePath").asText()).doesNotContain("photo.png");
        assertThat(get("/api/v1/media/" + mediaId + "/content", null).status()).isEqualTo(401);

        Response attached = attach(seller.token(), id, mediaId, true);
        assertThat(attached.status()).as(attached.body()).isEqualTo(200);
        JsonNode attachedListing = json(attached);
        assertThat(attachedListing.get("images")).hasSize(1);
        assertThat(attachedListing.get("images").get(0).get("primary").asBoolean()).isTrue();
        assertThat(get("/api/v1/media/" + mediaId + "/content", null).status()).isEqualTo(200);

        Response published = publish(seller.token(), id, 0);
        assertThat(published.status()).as(published.body()).isEqualTo(200);
        JsonNode active = json(published);
        assertThat(active.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(active.get("publishedAt").isNull()).isFalse();
        assertThat(get("/api/v1/listings/mine?status=ACTIVE", seller.token()).body()).contains(id);
    }

    @Test
    @DisplayName("AC-042: publishing without an image returns the field-level prerequisite")
    void publish_withoutImage_isRejected() {
        Registered seller = register("no-image-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "No image camera", category);

        Response published = publish(seller.token(), id, 0);
        assertThat(published.status()).isEqualTo(422);
        assertThat(code(published)).isEqualTo("MARKETPLACE_LISTING_NOT_PUBLISHABLE");
        assertThat(json(published).get("errors").toString()).contains("images");
        assertThat(count("SELECT count(*) FROM listing WHERE id = ?::uuid AND status = 'DRAFT'", id))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-045, AC-210: publishing an auction whose window has passed returns 400 and stays DRAFT")
    void publish_pastAuctionWindow_isRejected() throws InterruptedException {
        Registered seller = register("past-window-seller");
        String category = categoryId();
        Response created = post("/api/v1/listings",
                auctionBody("Past window camera", category, 1000, null, 100,
                        Instant.now().plusSeconds(3601).toString()), seller.token());
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String id = json(created).get("id").asText();
        Thread.sleep(2500);

        Response published = publish(seller.token(), id, 0);
        assertThat(published.status()).isEqualTo(400);
        assertThat(code(published)).isEqualTo("MARKETPLACE_INVALID_AUCTION_WINDOW");
        assertThat(count("SELECT count(*) FROM listing WHERE id = ?::uuid AND status = 'DRAFT'", id))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-043, AC-051: ownership and seller capability are enforced")
    void authorization_requiresOwnerAndSellerRole() {
        Registered owner = register("owner-seller");
        Registered other = register("other-seller");
        Registered admin = admin("owner-admin");
        Registered noSeller = register("no-seller");
        jdbc.update("DELETE FROM user_role WHERE user_id = ?::uuid AND role = 'SELLER'", noSeller.id());
        roleCache.invalidate(UUID.fromString(noSeller.id()));
        String category = categoryId();
        String id = createDraft(owner.token(), "Owned camera", category);

        Response foreign = put("/api/v1/listings/" + id + "?version=0",
                fixedBody("Changed camera", 3000, category), other.token());
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(code(foreign)).isEqualTo("MARKETPLACE_NOT_OWNER");
        Response foreignPublish = publish(other.token(), id, 0);
        assertThat(foreignPublish.status()).isEqualTo(403);
        assertThat(code(foreignPublish)).isEqualTo("MARKETPLACE_NOT_OWNER");
        Response foreignArchive = post("/api/v1/listings/" + id + "/archive", Map.of("version", 0),
                other.token());
        assertThat(foreignArchive.status()).isEqualTo(403);
        assertThat(code(foreignArchive)).isEqualTo("MARKETPLACE_NOT_OWNER");

        Response adminAttempt = put("/api/v1/listings/" + id + "?version=0",
                fixedBody("Changed camera", 3000, category), admin.token());
        assertThat(adminAttempt.status()).isEqualTo(403);
        assertThat(code(adminAttempt)).isEqualTo("MARKETPLACE_NOT_OWNER");

        Response missingSeller = post("/api/v1/listings", fixedBody("No seller camera", 2500, category),
                noSeller.token());
        assertThat(missingSeller.status()).isEqualTo(403);
        assertThat(code(missingSeller)).isEqualTo("MARKETPLACE_FORBIDDEN");
        assertThat(count("SELECT count(*) FROM listing WHERE seller_id = ?::uuid", noSeller.id())).isZero();
        assertThat(put("/api/v1/listings/" + id + "?version=0",
                fixedBody("No seller camera", 2500, category), noSeller.token()).status()).isEqualTo(403);
        assertThat(publish(noSeller.token(), id, 0).status()).isEqualTo(403);
        assertThat(post("/api/v1/listings/" + id + "/archive", Map.of("version", 0),
                noSeller.token()).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("AC-044: a stale version returns a conflict without writing")
    void update_staleVersion_isRejected() {
        Registered seller = register("version-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "Version camera", category);

        Response stale = put("/api/v1/listings/" + id + "?version=99",
                fixedBody("Stale camera", 3000, category), seller.token());
        assertThat(stale.status()).isEqualTo(409);
        assertThat(code(stale)).isEqualTo("MARKETPLACE_VERSION_CONFLICT");
        assertThat(count("SELECT count(*) FROM listing WHERE id = ?::uuid AND title = 'Version camera'", id))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-046, AC-177: archive is terminal and only drafts can be deleted")
    void archiveAndDelete_followStateRules() {
        Registered seller = register("archive-seller");
        String category = categoryId();
        String activeId = createActive(seller.token(), "Archive camera", category, 0).id();

        Response archived = post("/api/v1/listings/" + activeId + "/archive", Map.of("version", 1),
                seller.token());
        assertThat(archived.status()).as(archived.body()).isEqualTo(200);
        assertThat(json(archived).get("status").asText()).isEqualTo("ARCHIVED");
        assertThat(get("/api/v1/listings/mine?status=ARCHIVED", seller.token()).body()).contains(activeId);
        Response republish = publish(seller.token(), activeId, 2);
        assertThat(republish.status()).isEqualTo(409);
        assertThat(code(republish)).isEqualTo("MARKETPLACE_INVALID_STATE_TRANSITION");
        assertThat(delete("/api/v1/listings/" + activeId, seller.token()).status()).isEqualTo(409);

        String draftId = createDraft(seller.token(), "Delete camera", category);
        assertThat(delete("/api/v1/listings/" + draftId, seller.token()).status()).isEqualTo(204);
        assertThat(count("SELECT count(*) FROM listing WHERE id = ?::uuid", draftId)).isZero();
    }

    @Test
    @DisplayName("AC-048: editing an active listing writes exactly one immutable revision")
    void activeEdit_writesOneRevision() {
        Registered seller = register("revision-seller");
        String category = categoryId();
        String id = createActive(seller.token(), "Revision camera", category, 0).id();

        Response updated = put("/api/v1/listings/" + id + "?version=1",
                fixedBody("Revision camera updated", 3000, category), seller.token());
        assertThat(updated.status()).as(updated.body()).isEqualTo(200);
        assertThat(json(updated).get("version").asInt()).isEqualTo(2);

        List<Map<String, Object>> revisions = jdbc.queryForList(
                "SELECT snapshot, changed_by FROM listing_revision WHERE listing_id = ?::uuid ORDER BY revision_no",
                id);
        assertThat(revisions).hasSize(1);
        assertThat(String.valueOf(revisions.get(0).get("snapshot"))).contains("Revision camera");
        assertThat(String.valueOf(revisions.get(0).get("changed_by"))).isEqualTo(seller.id());
    }

    @Test
    @DisplayName("AC-048: image attach, reorder and remove on an active listing each write one revision")
    void activeImageEdits_writeRevisions() {
        Registered seller = register("image-revision-seller");
        String category = categoryId();
        ActiveListing active = createActive(seller.token(), "Image revision camera", category, 0);
        String id = active.id();
        JsonNode initial = json(get("/api/v1/listings/" + id + "/manage", seller.token()));
        String firstImageId = initial.get("images").get(0).get("id").asText();

        Response secondUpload = upload(seller.token(), png(400, 400), "second.png", "image/png");
        String secondMedia = json(secondUpload).get("mediaId").asText();
        Response attached = attach(seller.token(), id, secondMedia, false);
        assertThat(attached.status()).as(attached.body()).isEqualTo(200);
        String secondImageId = json(attached).get("images").get(1).get("id").asText();

        List<Map<String, Object>> revisions = jdbc.queryForList(
                "SELECT snapshot, changed_by FROM listing_revision WHERE listing_id = ?::uuid ORDER BY revision_no",
                id);
        assertThat(revisions).hasSize(1);
        String attachedSnapshot = String.valueOf(revisions.get(0).get("snapshot"));
        assertThat(attachedSnapshot).contains(firstImageId, "images").doesNotContain(secondImageId);

        Response reordered = patch("/api/v1/listings/" + id + "/images/" + secondImageId,
                Map.of("position", 0), seller.token());
        assertThat(reordered.status()).as(reordered.body()).isEqualTo(200);
        revisions = jdbc.queryForList(
                "SELECT snapshot, changed_by FROM listing_revision WHERE listing_id = ?::uuid ORDER BY revision_no",
                id);
        assertThat(revisions).hasSize(2);
        assertThat(String.valueOf(revisions.get(1).get("snapshot"))).contains(firstImageId, secondImageId);

        Response removed = delete("/api/v1/listings/" + id + "/images/" + firstImageId, seller.token());
        assertThat(removed.status()).as(removed.body()).isEqualTo(200);
        revisions = jdbc.queryForList(
                "SELECT snapshot, changed_by FROM listing_revision WHERE listing_id = ?::uuid ORDER BY revision_no",
                id);
        assertThat(revisions).hasSize(3);
        assertThat(String.valueOf(revisions.get(2).get("snapshot"))).contains(firstImageId, secondImageId);
        assertThat(revisions).allSatisfy(revision ->
                assertThat(String.valueOf(revision.get("changed_by"))).isEqualTo(seller.id()));
    }

    @Test
    @DisplayName("AC-052: eight images, reorder, primary selection and ninth-image rejection")
    void images_enforceLimitsOrderAndPrimary() {
        Registered seller = register("image-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "Image camera", category);
        List<String> mediaIds = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Response uploaded = upload(seller.token(), png(400, 400), "photo-" + i + ".png", "image/png");
            assertThat(uploaded.status()).as(uploaded.body()).isEqualTo(201);
            String mediaId = json(uploaded).get("mediaId").asText();
            mediaIds.add(mediaId);
            Response attached = attach(seller.token(), id, mediaId, i == 0);
            assertThat(attached.status()).as(attached.body()).isEqualTo(200);
        }
        JsonNode eight = json(get("/api/v1/listings/" + id + "/manage", seller.token()));
        assertThat(eight.get("images")).hasSize(8);
        String firstImageId = eight.get("images").get(0).get("id").asText();
        String secondImageId = eight.get("images").get(1).get("id").asText();

        Response reordered = patch("/api/v1/listings/" + id + "/images/" + firstImageId,
                Map.of("position", 7), seller.token());
        assertThat(reordered.status()).as(reordered.body()).isEqualTo(200);
        JsonNode order = json(reordered).get("images");
        assertThat(order.get(7).get("id").asText()).isEqualTo(firstImageId);

        Response primary = attach(seller.token(), id, mediaIds.get(1), true);
        assertThat(primary.status()).as(primary.body()).isEqualTo(200);
        JsonNode primaryImages = json(primary).get("images");
        assertThat(primaryImages.get(7).get("primary").asBoolean()).isFalse();
        assertThat(primaryImages.findValues("primary").stream().filter(JsonNode::asBoolean).count())
                .isEqualTo(1);
        assertThat(primaryImages.get(7).get("id").asText()).isEqualTo(firstImageId);
        assertThat(primaryImages.get(0).get("id").asText()).isEqualTo(secondImageId);
        assertThat(primaryImages.get(0).get("primary").asBoolean()).isTrue();

        Response ninth = upload(seller.token(), png(400, 400), "photo-9.png", "image/png");
        Response rejected = attach(seller.token(), id, json(ninth).get("mediaId").asText(), false);
        assertThat(rejected.status()).isEqualTo(400);
        assertThat(code(rejected)).isEqualTo("MARKETPLACE_IMAGE_LIMIT_EXCEEDED");

        Response removed = delete("/api/v1/listings/" + id + "/images/" + secondImageId, seller.token());
        assertThat(removed.status()).as(removed.body()).isEqualTo(200);
        JsonNode remaining = json(removed).get("images");
        assertThat(remaining).hasSize(7);
        assertThat(remaining.findValues("primary").stream().filter(JsonNode::asBoolean).count())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-047, AC-211: media type, dimensions, size and storage path are validated")
    void media_validationAndStorage() {
        Registered seller = register("media-seller");

        Response svg = upload(seller.token(), "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"
                .getBytes(StandardCharsets.UTF_8), "vector.svg", "image/svg+xml");
        assertThat(svg.status()).isEqualTo(400);
        assertThat(code(svg)).isEqualTo("MARKETPLACE_UNSUPPORTED_IMAGE");

        Response spoofed = upload(seller.token(), new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
                "fake.png", "image/png");
        assertThat(spoofed.status()).isEqualTo(400);
        assertThat(code(spoofed)).isEqualTo("MARKETPLACE_UNSUPPORTED_IMAGE");

        Response small = upload(seller.token(), png(399, 400), "small.png", "image/png");
        assertThat(small.status()).isEqualTo(400);
        assertThat(code(small)).isEqualTo("MARKETPLACE_UNSUPPORTED_IMAGE");

        byte[] tooLarge = new byte[6 * 1024 * 1024];
        Response large = upload(seller.token(), tooLarge, "large.png", "image/png");
        assertThat(large.status()).isEqualTo(413);
        assertThat(code(large)).isEqualTo("MARKETPLACE_IMAGE_TOO_LARGE");
        assertThat(count("SELECT count(*) FROM media_upload WHERE owner_id = ?::uuid", seller.id())).isZero();

        Response webp = upload(seller.token(), webp(400, 400), "photo.webp", "image/webp");
        assertThat(webp.status()).as(webp.body()).isEqualTo(201);
        assertThat(json(webp).get("contentType").asText()).isEqualTo("image/webp");
        assertThat(json(webp).get("storagePath").asText()).doesNotContain("photo.webp");

        Response jpeg = upload(seller.token(), jpeg(400, 400), "photo.jpg", "image/jpeg");
        assertThat(jpeg.status()).as(jpeg.body()).isEqualTo(201);
        assertThat(json(jpeg).get("contentType").asText()).isEqualTo("image/jpeg");

        Response tooWide = upload(seller.token(), pngBinary(6001, 6000), "wide.png", "image/png");
        assertThat(tooWide.status()).isEqualTo(400);
        assertThat(code(tooWide)).isEqualTo("MARKETPLACE_UNSUPPORTED_IMAGE");

        Response traversal = upload(seller.token(), png(400, 400), "../../evil.png", "image/png");
        assertThat(traversal.status()).as(traversal.body()).isEqualTo(201);
        String traversalPath = json(traversal).get("storagePath").asText();
        assertThat(traversalPath).doesNotContain("evil.png", "..");
        assertThat(traversalPath).startsWith("u/");
    }

    @Test
    @DisplayName("AC-212: unattached media is collected and draft deletion removes its file")
    void mediaCollectorAndDraftDeletion_removeFiles() throws IOException {
        Registered seller = register("gc-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "GC camera", category);

        Response uploaded = upload(seller.token(), png(400, 400), "gc.png", "image/png");
        String mediaId = json(uploaded).get("mediaId").asText();
        String storagePath = json(uploaded).get("storagePath").asText();
        Path stored = MEDIA_ROOT.resolve(storagePath);
        assertThat(Files.exists(stored)).isTrue();
        jdbc.update("UPDATE media_upload SET created_at = now() - interval '25 hours' WHERE id = ?::uuid",
                mediaId);
        assertThat(mediaCollector.collect()).isGreaterThanOrEqualTo(1);
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", mediaId)).isZero();
        assertThat(Files.exists(stored)).isFalse();

        Response attachedUpload = upload(seller.token(), png(400, 400), "draft.png", "image/png");
        String attachedMedia = json(attachedUpload).get("mediaId").asText();
        String attachedPath = json(attachedUpload).get("storagePath").asText();
        attach(seller.token(), id, attachedMedia, true);
        assertThat(delete("/api/v1/listings/" + id, seller.token()).status()).isEqualTo(204);
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", attachedMedia)).isZero();
        assertThat(Files.exists(MEDIA_ROOT.resolve(attachedPath))).isFalse();

        Registered other = register("gc-other-seller");
        String otherDraft = createDraft(other.token(), "Foreign GC camera", category);
        Response foreignUpload = upload(other.token(), png(400, 400), "foreign.png", "image/png");
        String foreignMedia = json(foreignUpload).get("mediaId").asText();
        String foreignPath = json(foreignUpload).get("storagePath").asText();
        assertThat(attach(other.token(), otherDraft, foreignMedia, true).status()).isEqualTo(200);
        assertThat(mediaCollector.collect()).isGreaterThanOrEqualTo(0);
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", foreignMedia)).isEqualTo(1);
        assertThat(Files.exists(MEDIA_ROOT.resolve(foreignPath))).isTrue();

        Response detachedUpload = upload(seller.token(), png(400, 400), "detached.png", "image/png");
        String detachedMedia = json(detachedUpload).get("mediaId").asText();
        String detachedPath = json(detachedUpload).get("storagePath").asText();
        String detachedDraft = createDraft(seller.token(), "Detached GC camera", category);
        Response detachedAttached = attach(seller.token(), detachedDraft, detachedMedia, true);
        String detachedImage = json(detachedAttached).get("images").get(0).get("id").asText();
        assertThat(delete("/api/v1/listings/" + detachedDraft + "/images/" + detachedImage,
                seller.token()).status()).isEqualTo(200);
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", detachedMedia)).isZero();
        assertThat(Files.exists(MEDIA_ROOT.resolve(detachedPath))).isFalse();
        assertThat(mediaCollector.collect()).isGreaterThanOrEqualTo(0);
        assertThat(count("SELECT count(*) FROM media_upload WHERE id = ?::uuid", detachedMedia)).isZero();
    }

    @Test
    @DisplayName("AC-213: sale mode can switch before the first bid and is locked afterwards")
    void auctionTerms_lockAfterFirstBid() {
        Registered seller = register("auction-seller");
        String category = categoryId();
        String id = createDraft(seller.token(), "Auction camera", category);

        Response switched = put("/api/v1/listings/" + id + "?version=0",
                auctionBody("Auction camera", category, 1000, null, 100,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(switched.status()).as(switched.body()).isEqualTo(200);
        assertThat(json(switched).get("saleMode").asText()).isEqualTo("AUCTION");
        assertThat(count("SELECT count(*) FROM auction WHERE listing_id = ?::uuid", id)).isEqualTo(1);

        Response switchedBack = put("/api/v1/listings/" + id + "?version=1",
                fixedBody("Auction camera", 2500, category), seller.token());
        assertThat(switchedBack.status()).as(switchedBack.body()).isEqualTo(200);
        assertThat(json(switchedBack).get("saleMode").asText()).isEqualTo("FIXED_PRICE");
        assertThat(count("SELECT count(*) FROM auction WHERE listing_id = ?::uuid", id)).isZero();

        Response switchedAgain = put("/api/v1/listings/" + id + "?version=2",
                auctionBody("Auction camera", category, 1000, null, 100,
                        Instant.now().plusSeconds(7200).toString()), seller.token());
        assertThat(switchedAgain.status()).as(switchedAgain.body()).isEqualTo(200);
        assertThat(json(switchedAgain).get("saleMode").asText()).isEqualTo("AUCTION");
        assertThat(count("SELECT count(*) FROM auction WHERE listing_id = ?::uuid", id)).isEqualTo(1);

        jdbc.update("UPDATE auction SET bid_count = 1 WHERE listing_id = ?::uuid", id);
        Response locked = put("/api/v1/listings/" + id + "?version=3",
                fixedBody("Auction camera", 2500, category), seller.token());
        assertThat(locked.status()).isEqualTo(409);
        assertThat(code(locked)).isEqualTo("MARKETPLACE_AUCTION_TERMS_LOCKED");
        assertThat(count("SELECT count(*) FROM listing WHERE id = ?::uuid AND sale_mode = 'AUCTION'", id))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM auction WHERE listing_id = ?::uuid", id)).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-179: an active order blocks archive until it is cancelled")
    void archive_isBlockedByActiveOrder() {
        Registered seller = register("order-seller");
        Registered buyer = register("order-buyer");
        String category = categoryId();
        String id = createActive(seller.token(), "Order camera", category, 0).id();
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS marketplace_order (
                    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                    listing_id uuid NOT NULL,
                    status text NOT NULL
                )
                """);
        UUID orderId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO marketplace_order (id, listing_id, buyer_id, seller_id, origin, sale_mode,
                    item_price_minor, fee_minor, total_minor, payment_due_at, created_at, updated_at, status)
                VALUES (?, ?::uuid, ?::uuid, ?::uuid, 'BUY_NOW', 'FIXED_PRICE', 100, 0, 100,
                    now() + interval '2 days', now(), now(), 'AWAITING_PAYMENT')
                """, orderId, id, buyer.id(), seller.id());

        Response blocked = post("/api/v1/listings/" + id + "/archive", Map.of("version", 1), seller.token());
        assertThat(blocked.status()).isEqualTo(409);
        assertThat(code(blocked)).isEqualTo("MARKETPLACE_LISTING_HAS_ACTIVE_ORDER");

        jdbc.update("UPDATE marketplace_order SET status = 'CANCELLED' WHERE id = ?", orderId);
        Response archived = post("/api/v1/listings/" + id + "/archive", Map.of("version", 1), seller.token());
        assertThat(archived.status()).as(archived.body()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-165: seller list filters by status and foreign reads return 404")
    void sellerListAndForeignRead() {
        Registered seller = register("list-seller");
        Registered other = register("list-other");
        String category = categoryId();
        String draft = createDraft(seller.token(), "List draft", category);
        createActive(seller.token(), "List active", category, 0);

        Response all = get("/api/v1/listings/mine?page=0&size=20", seller.token());
        assertThat(all.status()).isEqualTo(200);
        assertThat(json(all).get("content")).hasSize(2);
        Response drafts = get("/api/v1/listings/mine?status=DRAFT&page=0&size=20", seller.token());
        assertThat(json(drafts).get("content")).hasSize(1);
        assertThat(json(drafts).get("content").get(0).get("id").asText()).isEqualTo(draft);

        Response foreign = get("/api/v1/listings/" + draft + "/manage", other.token());
        assertThat(foreign.status()).isEqualTo(404);
        Response categories = get("/api/v1/categories", null);
        assertThat(categories.status()).isEqualTo(200);
        assertThat(categories.body()).contains("Electronics");
        assertThat(get("/api/v1/listings/mine?status=NOPE", seller.token()).status()).isEqualTo(400);
    }

    private String createDraft(String token, String title, String category) {
        Response response = post("/api/v1/listings", fixedBody(title, 2500, category), token);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return json(response).get("id").asText();
    }

    private ActiveListing createActive(String token, String title, String category, int ignoredVersion) {
        String id = createDraft(token, title, category);
        Response uploaded = upload(token, png(400, 400), "active.png", "image/png");
        String mediaId = json(uploaded).get("mediaId").asText();
        assertThat(attach(token, id, mediaId, true).status()).isEqualTo(200);
        Response published = publish(token, id, 0);
        assertThat(published.status()).as(published.body()).isEqualTo(200);
        JsonNode body = json(published);
        return new ActiveListing(id, body.get("version").asInt());
    }

    private Response upload(String token, byte[] content, String filename, String contentType) {
        return http.multipart("/api/v1/media/uploads", bearer(token), Map.of("purpose", "LISTING"),
                "file", filename, contentType, content);
    }

    private Response attach(String token, String listingId, String mediaId, boolean primary) {
        return post("/api/v1/listings/" + listingId + "/images",
                Map.of("mediaId", mediaId, "primary", primary), token);
    }

    private Response publish(String token, String listingId, int version) {
        return post("/api/v1/listings/" + listingId + "/publish", Map.of("version", version), token);
    }

    private String categoryId() {
        Response response = get("/api/v1/categories", null);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return json(response).get(0).get("id").asText();
    }

    private Map<String, Object> fixedBody(String title, long priceMinor, String categoryId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "A fully working item with a detailed and honest description.");
        body.put("categoryId", categoryId);
        body.put("condition", "GOOD");
        body.put("saleMode", "FIXED_PRICE");
        body.put("price", money(priceMinor));
        return body;
    }

    private Map<String, Object> auctionBody(String title, String categoryId, long startMinor,
            Integer reserveMinor, long incrementMinor, String endsAt) {
        Map<String, Object> auction = new LinkedHashMap<>();
        auction.put("startPrice", money(startMinor));
        if (reserveMinor != null) {
            auction.put("reservePrice", money(reserveMinor));
        }
        auction.put("minimumIncrement", money(incrementMinor));
        auction.put("endsAt", endsAt);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "A fully working item with a detailed and honest description.");
        body.put("categoryId", categoryId);
        body.put("condition", "GOOD");
        body.put("saleMode", "AUCTION");
        body.put("auction", auction);
        return body;
    }

    private Map<String, Object> auctionBodyWithBuyNow(String title, String categoryId, long startMinor,
            Integer reserveMinor, long incrementMinor, long buyNowMinor, String endsAt) {
        Map<String, Object> body = auctionBody(title, categoryId, startMinor, reserveMinor, incrementMinor,
                endsAt);
        @SuppressWarnings("unchecked")
        Map<String, Object> auction = (Map<String, Object>) body.get("auction");
        auction.put("buyNowPrice", money(buyNowMinor));
        return body;
    }

    private static Map<String, Object> money(long amountMinor) {
        return Map.of("amountMinor", amountMinor, "currency", "EUR");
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
        Response response = post("/api/v1/auth/register", body, null);
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        JsonNode json = json(response);
        return new Registered(email, json.get("user").get("id").asText(),
                json.get("accessToken").asText());
    }

    private Registered admin(String prefix) {
        Registered user = register(prefix);
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?::uuid, 'ADMIN')", user.id());
        roleCache.invalidate(UUID.fromString(user.id()));
        return user;
    }

    private Response get(String path, String token) {
        return http.get(path, token == null ? Map.of() : bearer(token));
    }

    private Response post(String path, Object body, String token) {
        return http.post(path, json(body), jsonAuth(token));
    }

    private Response put(String path, Object body, String token) {
        return http.exchange("PUT", path, jsonAuth(token), json(body));
    }

    private Response patch(String path, Object body, String token) {
        return http.exchange("PATCH", path, jsonAuth(token), json(body));
    }

    private Response delete(String path, String token) {
        return http.exchange("DELETE", path, bearer(token), null);
    }

    private static Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    private static Map<String, String> jsonAuth(String token) {
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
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

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private static byte[] png(int width, int height) {
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create PNG", ex);
        }
    }

    private static byte[] jpeg(int width, int height) {
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "jpeg", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create JPEG", ex);
        }
    }

    private static byte[] pngBinary(int width, int height) {
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create PNG", ex);
        }
    }

    private static byte[] webp(int width, int height) {
        byte[] bytes = new byte[40];
        bytes[0] = 'R';
        bytes[1] = 'I';
        bytes[2] = 'F';
        bytes[3] = 'F';
        bytes[4] = 32;
        bytes[8] = 'W';
        bytes[9] = 'E';
        bytes[10] = 'B';
        bytes[11] = 'P';
        bytes[12] = 'V';
        bytes[13] = 'P';
        bytes[14] = '8';
        bytes[15] = 'X';
        bytes[16] = 10;
        putUInt24(bytes, 24, width - 1);
        putUInt24(bytes, 27, height - 1);
        return bytes;
    }

    private static void putUInt24(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value & 0xFF);
        bytes[offset + 1] = (byte) ((value >> 8) & 0xFF);
        bytes[offset + 2] = (byte) ((value >> 16) & 0xFF);
    }

    private static Path createMediaRoot() {
        try {
            return Files.createTempDirectory("marketplace-feat005-media-");
        } catch (IOException ex) {
            throw new IllegalStateException("Could not create media root", ex);
        }
    }

    private record Registered(String email, String id, String token) {
    }

    private record ActiveListing(String id, int version) {
    }
}
