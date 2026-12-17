package com.marketplace.selling.infrastructure;

import com.marketplace.platform.domain.Money;
import com.marketplace.selling.domain.AuctionRow;
import com.marketplace.selling.domain.CategoryRef;
import com.marketplace.selling.domain.ListingImageRow;
import com.marketplace.selling.domain.ListingQuery;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.selling.domain.ListingRow;
import com.marketplace.selling.domain.MediaUploadRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for selling, media and auction terms.
 */
@Repository
public class JdbcSellingRepository implements ListingRepository {

    private static final String LISTING_COLUMNS = """
            l.id, l.seller_id, l.category_id, c.slug::text AS category_slug, c.name AS category_name,
            l.title, l.description, l.condition, l.sale_mode, l.status, l.price_minor, l.version,
            l.published_at, l.archived_at, l.suspended_reason_code, l.created_at, l.updated_at
            """;

    private final JdbcTemplate jdbc;

    public JdbcSellingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CategoryRef> findCategory(UUID id) {
        return jdbc.query("""
                SELECT id, slug::text AS slug, name, active FROM category WHERE id = ?
                """, this::mapCategory, id).stream().findFirst();
    }

    @Override
    public List<CategoryRef> findActiveCategories() {
        return jdbc.query("""
                SELECT id, slug::text AS slug, name, active FROM category
                WHERE active ORDER BY sort_order, name, id
                """, this::mapCategory);
    }

    @Override
    public UUID insertListing(UUID sellerId, UUID categoryId, String title, String description, String condition,
            String saleMode, Money price, Instant now) {
        return jdbc.queryForObject("""
                INSERT INTO listing (seller_id, category_id, title, description, condition, sale_mode,
                                     status, price_minor, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?)
                RETURNING id
                """, UUID.class, sellerId, categoryId, title, description, condition, saleMode,
                price == null ? null : price.amountMinor(), ts(now), ts(now));
    }

    @Override
    public Optional<ListingRow> findListing(UUID id) {
        return jdbc.query("""
                SELECT %s FROM listing l JOIN category c ON c.id = l.category_id WHERE l.id = ?
                """.formatted(LISTING_COLUMNS), this::mapListing, id).stream().findFirst();
    }

    @Override
    public Optional<ListingRow> findListingForUpdate(UUID id) {
        return jdbc.query("""
                SELECT %s FROM listing l JOIN category c ON c.id = l.category_id
                WHERE l.id = ? FOR UPDATE OF l
                """.formatted(LISTING_COLUMNS), this::mapListing, id).stream().findFirst();
    }

    @Override
    public int updateListing(UUID id, UUID categoryId, String title, String description, String condition,
            String saleMode, Money price, int version, Instant now) {
        return jdbc.update("""
                UPDATE listing SET category_id = ?, title = ?, description = ?, condition = ?, sale_mode = ?,
                    price_minor = ?, version = version + 1, updated_at = ?
                WHERE id = ? AND version = ?
                """, categoryId, title, description, condition, saleMode,
                price == null ? null : price.amountMinor(), ts(now), id, version);
    }

    @Override
    public int updateListingStatus(UUID id, String status, int version, Instant now, Instant publishedAt,
            Instant archivedAt) {
        return jdbc.update("""
                UPDATE listing SET status = ?, version = version + 1, updated_at = ?,
                    published_at = COALESCE(?, published_at), archived_at = COALESCE(?, archived_at)
                WHERE id = ? AND version = ?
                """, status, ts(now), ts(publishedAt), ts(archivedAt), id, version);
    }

    @Override
    public void deleteListing(UUID id) {
        jdbc.update("DELETE FROM listing WHERE id = ?", id);
    }

    @Override
    public List<ListingRow> findSellerListings(ListingQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);
        args.add(query.size());
        args.add(query.page() * query.size());
        return jdbc.query("""
                SELECT %s FROM listing l JOIN category c ON c.id = l.category_id
                %s ORDER BY l.updated_at DESC, l.id DESC LIMIT ? OFFSET ?
                """.formatted(LISTING_COLUMNS, where), this::mapListing, args.toArray());
    }

    @Override
    public long countSellerListings(ListingQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args);
        Long count = jdbc.queryForObject("SELECT count(*) FROM listing l " + where, Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    private String where(ListingQuery query, List<Object> args) {
        StringBuilder sql = new StringBuilder("WHERE l.seller_id = ?");
        args.add(query.sellerId());
        if (query.status() != null) {
            sql.append(" AND l.status = ?");
            args.add(query.status());
        }
        return sql.toString();
    }

    @Override
    public Optional<AuctionRow> findAuction(UUID listingId) {
        return jdbc.query("""
                SELECT listing_id, start_price_minor, reserve_price_minor, buy_now_price_minor,
                       min_increment_minor, starts_at, ends_at, status, current_high_bid_id, bid_count
                FROM auction WHERE listing_id = ?
                """, this::mapAuction, listingId).stream().findFirst();
    }

    @Override
    public Optional<AuctionRow> findAuctionForUpdate(UUID listingId) {
        return jdbc.query("""
                SELECT listing_id, start_price_minor, reserve_price_minor, buy_now_price_minor,
                       min_increment_minor, starts_at, ends_at, status, current_high_bid_id, bid_count
                FROM auction WHERE listing_id = ? FOR UPDATE
                """, this::mapAuction, listingId).stream().findFirst();
    }

    @Override
    public void insertAuction(UUID listingId, Money startPrice, Money reservePrice, Money buyNowPrice,
            Money minimumIncrement, Instant startsAt, Instant endsAt, String status, Instant now) {
        jdbc.update("""
                INSERT INTO auction (listing_id, start_price_minor, reserve_price_minor, buy_now_price_minor,
                                     min_increment_minor, starts_at, ends_at, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, listingId, startPrice.amountMinor(), amount(reservePrice), amount(buyNowPrice),
                minimumIncrement.amountMinor(), ts(startsAt), ts(endsAt), status, ts(now), ts(now));
    }

    @Override
    public void updateAuction(UUID listingId, Money startPrice, Money reservePrice, Money buyNowPrice,
            Money minimumIncrement, Instant startsAt, Instant endsAt, String status, Instant now) {
        jdbc.update("""
                UPDATE auction SET start_price_minor = ?, reserve_price_minor = ?, buy_now_price_minor = ?,
                    min_increment_minor = ?, starts_at = ?, ends_at = ?, status = ?, version = version + 1,
                    updated_at = ?
                WHERE listing_id = ?
                """, startPrice.amountMinor(), amount(reservePrice), amount(buyNowPrice),
                minimumIncrement.amountMinor(), ts(startsAt), ts(endsAt), status, ts(now), listingId);
    }

    @Override
    public void deleteAuction(UUID listingId) {
        jdbc.update("DELETE FROM auction WHERE listing_id = ?", listingId);
    }

    @Override
    public void setAuctionOpen(UUID listingId, Instant startsAt, Instant endsAt, Instant now) {
        jdbc.update("""
                UPDATE auction SET status = 'OPEN', starts_at = ?, ends_at = ?, version = version + 1,
                    updated_at = ? WHERE listing_id = ?
                """, ts(startsAt), ts(endsAt), ts(now), listingId);
    }

    @Override
    public void cancelAuction(UUID listingId, Instant now) {
        jdbc.update("""
                UPDATE auction SET status = 'CANCELLED', version = version + 1, updated_at = ?
                WHERE listing_id = ? AND status IN ('SCHEDULED','OPEN')
                """, ts(now), listingId);
    }

    @Override
    public List<ListingImageRow> findImages(UUID listingId) {
        return jdbc.query("""
                SELECT id, media_id, object_key, content_type, byte_size, width, height, position, is_primary
                FROM listing_image WHERE listing_id = ? ORDER BY position, id
                """, this::mapImage, listingId);
    }

    @Override
    public Optional<ListingImageRow> findImage(UUID listingId, UUID imageId) {
        return jdbc.query("""
                SELECT id, media_id, object_key, content_type, byte_size, width, height, position, is_primary
                FROM listing_image WHERE listing_id = ? AND id = ?
                """, this::mapImage, listingId, imageId).stream().findFirst();
    }

    @Override
    public Optional<ListingImageRow> findImageByMedia(UUID listingId, UUID mediaId) {
        return jdbc.query("""
                SELECT id, media_id, object_key, content_type, byte_size, width, height, position, is_primary
                FROM listing_image WHERE listing_id = ? AND media_id = ?
                """, this::mapImage, listingId, mediaId).stream().findFirst();
    }

    @Override
    public void setPrimary(UUID listingId, UUID imageId) {
        jdbc.update("UPDATE listing_image SET is_primary = true WHERE listing_id = ? AND id = ?",
                listingId, imageId);
    }

    @Override
    public void insertImageWithId(UUID id, UUID listingId, MediaUploadRow media, int position, boolean primary,
            Instant now) {
        jdbc.update("""
                INSERT INTO listing_image (id, listing_id, media_id, object_key, content_type, byte_size, width,
                                           height, position, is_primary, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, listingId, media.id(), media.storagePath(), media.contentType(), media.byteSize(),
                media.width(), media.height(), position, primary, ts(now));
    }

    @Override
    public int countImages(UUID listingId) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM listing_image WHERE listing_id = ?",
                Integer.class, listingId);
        return count == null ? 0 : count;
    }

    @Override
    public void insertImage(UUID listingId, MediaUploadRow media, int position, boolean primary, Instant now) {
        jdbc.update("""
                INSERT INTO listing_image (listing_id, media_id, object_key, content_type, byte_size, width,
                                           height, position, is_primary, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, listingId, media.id(), media.storagePath(), media.contentType(), media.byteSize(),
                media.width(), media.height(), position, primary, ts(now));
    }

    @Override
    public void clearPrimary(UUID listingId) {
        jdbc.update("UPDATE listing_image SET is_primary = false WHERE listing_id = ?", listingId);
    }

    @Override
    public void deleteImages(UUID listingId) {
        jdbc.update("DELETE FROM listing_image WHERE listing_id = ?", listingId);
    }

    @Override
    public void deleteImage(UUID listingId, UUID imageId) {
        jdbc.update("DELETE FROM listing_image WHERE listing_id = ? AND id = ?", listingId, imageId);
    }

    @Override
    public void insertRevision(UUID listingId, int revisionNo, UUID changedBy, String summary, String snapshot,
            Instant now) {
        jdbc.update("""
                INSERT INTO listing_revision (listing_id, revision_no, changed_by, changed_at, change_summary,
                                              snapshot)
                VALUES (?, ?, ?, ?, ?, ?::jsonb)
                """, listingId, revisionNo, changedBy, ts(now), summary, snapshot);
    }

    @Override
    public int nextRevisionNo(UUID listingId) {
        Integer next = jdbc.queryForObject("""
                SELECT COALESCE(max(revision_no), 0) + 1 FROM listing_revision WHERE listing_id = ?
                """, Integer.class, listingId);
        return next == null ? 1 : next;
    }

    @Override
    public Optional<MediaUploadRow> findMedia(UUID mediaId) {
        return jdbc.query("""
                SELECT id, owner_id, storage_path, purpose, content_type, byte_size, width, height, status,
                       created_at
                FROM media_upload WHERE id = ?
                """, this::mapMedia, mediaId).stream().findFirst();
    }

    @Override
    public void insertMedia(UUID mediaId, UUID ownerId, String storagePath, String purpose, String contentType,
            long byteSize, int width, int height, Instant now) {
        jdbc.update("""
                INSERT INTO media_upload (id, owner_id, storage_path, purpose, content_type, byte_size, width,
                                          height, status, created_at, completed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'READY', ?, ?)
                """, mediaId, ownerId, storagePath, purpose, contentType, byteSize, width, height, ts(now),
                ts(now));
    }

    @Override
    public void updateMediaStatus(UUID mediaId, String status) {
        jdbc.update("UPDATE media_upload SET status = ? WHERE id = ?", status, mediaId);
    }

    @Override
    public void deleteMedia(UUID mediaId) {
        jdbc.update("DELETE FROM media_upload WHERE id = ?", mediaId);
    }

    @Override
    public boolean isMediaAttached(UUID mediaId) {
        Integer count = jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM listing_image WHERE media_id = ?)
                     + (SELECT count(*) FROM banner WHERE media_id = ?)
                """, Integer.class, mediaId, mediaId);
        return count != null && count > 0;
    }

    @Override
    public List<MediaUploadRow> findOrphanMedia(Instant readyBefore, int limit) {
        return jdbc.query("""
                SELECT id, owner_id, storage_path, purpose, content_type, byte_size, width, height, status,
                       created_at
                FROM media_upload m
                WHERE NOT EXISTS (SELECT 1 FROM listing_image i WHERE i.media_id = m.id)
                  AND NOT EXISTS (SELECT 1 FROM banner b WHERE b.media_id = m.id)
                  AND (m.status = 'DELETED' OR (m.status = 'READY' AND m.created_at < ?))
                ORDER BY m.created_at LIMIT ?
                """, this::mapMedia, ts(readyBefore), limit);
    }

    @Override
    public boolean hasActiveOrder(UUID listingId) {
        Boolean value = jdbc.queryForObject("SELECT listing_has_active_order(?)", Boolean.class, listingId);
        return Boolean.TRUE.equals(value);
    }

    @Override
    public boolean hasAnyOrder(UUID listingId) {
        Boolean value = jdbc.queryForObject("SELECT listing_has_any_order(?)", Boolean.class, listingId);
        return Boolean.TRUE.equals(value);
    }

    private CategoryRef mapCategory(ResultSet rs, int row) throws SQLException {
        return new CategoryRef(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                rs.getBoolean("active"));
    }

    private ListingRow mapListing(ResultSet rs, int row) throws SQLException {
        Long price = rs.getObject("price_minor", Long.class);
        return new ListingRow(rs.getObject("id", UUID.class), rs.getObject("seller_id", UUID.class),
                rs.getObject("category_id", UUID.class), rs.getString("category_slug"),
                rs.getString("category_name"), rs.getString("title"), rs.getString("description"),
                rs.getString("condition"), rs.getString("sale_mode"), rs.getString("status"),
                price == null ? null : Money.eur(price), rs.getInt("version"), instant(rs, "published_at"),
                instant(rs, "archived_at"), rs.getString("suspended_reason_code"), instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private AuctionRow mapAuction(ResultSet rs, int row) throws SQLException {
        Long reserve = rs.getObject("reserve_price_minor", Long.class);
        Long buyNow = rs.getObject("buy_now_price_minor", Long.class);
        return new AuctionRow(rs.getObject("listing_id", UUID.class),
                Money.eur(rs.getLong("start_price_minor")), reserve == null ? null : Money.eur(reserve),
                buyNow == null ? null : Money.eur(buyNow), Money.eur(rs.getLong("min_increment_minor")),
                instant(rs, "starts_at"), instant(rs, "ends_at"), rs.getString("status"),
                rs.getObject("current_high_bid_id", UUID.class), rs.getInt("bid_count"));
    }

    private ListingImageRow mapImage(ResultSet rs, int row) throws SQLException {
        return new ListingImageRow(rs.getObject("id", UUID.class), rs.getObject("media_id", UUID.class),
                rs.getString("object_key"), rs.getString("content_type"), rs.getLong("byte_size"),
                rs.getInt("width"), rs.getInt("height"), rs.getInt("position"), rs.getBoolean("is_primary"));
    }

    private MediaUploadRow mapMedia(ResultSet rs, int row) throws SQLException {
        return new MediaUploadRow(rs.getObject("id", UUID.class), rs.getObject("owner_id", UUID.class),
                rs.getString("storage_path"), rs.getString("purpose"), rs.getString("content_type"),
                rs.getLong("byte_size"), rs.getInt("width"), rs.getInt("height"), rs.getString("status"),
                instant(rs, "created_at"));
    }

    private static Long amount(Money money) {
        return money == null ? null : money.amountMinor();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp ts(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
