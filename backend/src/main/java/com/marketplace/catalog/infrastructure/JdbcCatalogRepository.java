package com.marketplace.catalog.infrastructure;

import com.marketplace.catalog.domain.CatalogListing;
import com.marketplace.catalog.domain.CatalogQuery;
import com.marketplace.catalog.domain.CatalogRepository;
import com.marketplace.platform.domain.Money;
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
 * PostgreSQL read adapter for public catalog search and detail (FEAT-006).
 */
@Repository
public class JdbcCatalogRepository implements CatalogRepository {

    private static final String COLUMNS = """
            l.id, l.title, l.description, l.condition, l.sale_mode, l.status, l.price_minor,
            l.published_at, c.id AS category_id, c.slug::text AS category_slug, c.name AS category_name,
            u.id AS seller_id, u.display_name AS seller_display_name, u.city AS seller_city,
            u.email::text AS seller_email, u.phone_e164 AS seller_phone, u.status AS seller_status,
            u.contact_sharing_enabled,
            a.start_price_minor, a.reserve_price_minor, a.buy_now_price_minor, a.min_increment_minor,
            a.ends_at, a.status AS auction_status, a.bid_count, a.final_price_minor,
            COALESCE(a.final_price_minor,
                     (SELECT b.amount_minor FROM bid b WHERE b.id = a.current_high_bid_id),
                     a.start_price_minor, l.price_minor) AS current_price_minor,
            (SELECT i.media_id FROM listing_image i WHERE i.listing_id = l.id
             ORDER BY i.is_primary DESC, i.position, i.id LIMIT 1) AS primary_media_id,
            (SELECT avg(r.stars) FROM order_rating r WHERE r.listing_id = l.id) AS rating_average,
            (SELECT count(*) FROM order_rating r WHERE r.listing_id = l.id) AS rating_count,
            (SELECT count(*) FROM listing_comment cm
             WHERE cm.listing_id = l.id AND cm.deleted_at IS NULL) AS comment_count
            """;

    private static final String FROM = """
            FROM listing l
            JOIN category c ON c.id = l.category_id
            JOIN app_user u ON u.id = l.seller_id
            LEFT JOIN auction a ON a.listing_id = l.id
            """;

    private final JdbcTemplate jdbc;

    public JdbcCatalogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CatalogListing> search(CatalogQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args, true);
        args.add(query.size());
        args.add((long) query.page() * query.size());
        String order = order(query.sort());
        String sql = "SELECT " + COLUMNS + " " + FROM + " " + where + " ORDER BY " + order
                + " LIMIT ? OFFSET ?";
        return jdbc.query(sql, this::mapListing, args.toArray());
    }

    @Override
    public long count(CatalogQuery query) {
        List<Object> args = new ArrayList<>();
        String where = where(query, args, true);
        Long count = jdbc.queryForObject("SELECT count(*) " + FROM + where, Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    @Override
    public Optional<CatalogListing> findListing(UUID id) {
        return jdbc.query("SELECT %s %s WHERE l.id = ?".formatted(COLUMNS, FROM), this::mapListing, id)
                .stream().findFirst();
    }

    @Override
    public List<CatalogImage> findImages(UUID listingId) {
        return jdbc.query("""
                SELECT id, media_id, object_key, content_type, width, height, position, is_primary
                FROM listing_image WHERE listing_id = ? ORDER BY position, id
                """, (rs, row) -> new CatalogImage(rs.getObject("id", UUID.class),
                rs.getObject("media_id", UUID.class), rs.getString("object_key"),
                rs.getString("content_type"), rs.getInt("width"), rs.getInt("height"),
                rs.getInt("position"), rs.getBoolean("is_primary")), listingId);
    }

    @Override
    public boolean categoryExists(String slug) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM category WHERE slug = ?::citext",
                Integer.class, slug);
        return count != null && count > 0;
    }

    private String where(CatalogQuery query, List<Object> args, boolean activeOnly) {
        StringBuilder sql = new StringBuilder("WHERE 1 = 1");
        if (activeOnly) {
            sql.append(" AND l.status = 'ACTIVE'");
        }
        String keyword = query.keyword() == null ? null : keywordQuery(query.keyword());
        if (keyword != null) {
            sql.append(" AND l.search_vector @@ to_tsquery('simple', ?)");
            args.add(keyword);
        }
        if (query.categorySlug() != null) {
            sql.append(" AND c.slug = ?::citext");
            args.add(query.categorySlug());
        }
        if (query.saleMode() != null) {
            sql.append(" AND l.sale_mode = ?");
            args.add(query.saleMode());
        }
        if (query.minPriceMinor() != null) {
            sql.append(" AND COALESCE(a.start_price_minor, l.price_minor) >= ?");
            args.add(query.minPriceMinor());
        }
        if (query.maxPriceMinor() != null) {
            sql.append(" AND COALESCE(a.start_price_minor, l.price_minor) <= ?");
            args.add(query.maxPriceMinor());
        }
        if (query.postedFrom() != null) {
            sql.append(" AND l.published_at >= ?");
            args.add(Timestamp.from(query.postedFrom()));
        }
        if (query.postedTo() != null) {
            sql.append(" AND l.published_at <= ?");
            args.add(Timestamp.from(query.postedTo()));
        }
        return sql.toString();
    }

    private static String order(String sort) {
        return switch (sort) {
            case "ending_soon" -> "a.ends_at ASC NULLS LAST, l.id ASC";
            case "price_asc" -> "COALESCE(a.start_price_minor, l.price_minor) ASC, l.id ASC";
            case "price_desc" -> "COALESCE(a.start_price_minor, l.price_minor) DESC, l.id DESC";
            default -> "l.created_at DESC, l.id DESC";
        };
    }

    private static String keywordQuery(String keyword) {
        StringBuilder query = new StringBuilder();
        for (String token : keyword.trim().split("\\s+")) {
            String clean = token.replaceAll("[^\\p{L}\\p{N}]", "");
            if (clean.isEmpty()) {
                continue;
            }
            if (!query.isEmpty()) {
                query.append(" & ");
            }
            query.append(clean);
        }
        return query.isEmpty() ? null : query + ":*";
    }

    private CatalogListing mapListing(ResultSet rs, int row) throws SQLException {
        Long price = rs.getObject("price_minor", Long.class);
        Long current = rs.getObject("current_price_minor", Long.class);
        Long start = rs.getObject("start_price_minor", Long.class);
        Long reserve = rs.getObject("reserve_price_minor", Long.class);
        Long buyNow = rs.getObject("buy_now_price_minor", Long.class);
        Long increment = rs.getObject("min_increment_minor", Long.class);
        return new CatalogListing(rs.getObject("id", UUID.class), rs.getString("title"),
                rs.getString("description"), rs.getString("condition"), rs.getString("sale_mode"),
                rs.getString("status"), money(price), money(current), money(start), money(reserve),
                money(buyNow), money(increment), instant(rs, "ends_at"), rs.getString("auction_status"),
                rs.getInt("bid_count"), money(rs.getObject("final_price_minor", Long.class)),
                instant(rs, "published_at"),
                rs.getObject("primary_media_id", UUID.class), rs.getObject("seller_id", UUID.class),
                rs.getString("seller_display_name"), rs.getString("seller_city"),
                rs.getString("seller_email"), rs.getString("seller_phone"),
                rs.getString("seller_status"), rs.getBoolean("contact_sharing_enabled"),
                rs.getObject("category_id", UUID.class), rs.getString("category_slug"),
                rs.getString("category_name"), ratingAverage(rs),
                rs.getInt("rating_count"), rs.getInt("comment_count"));
    }

    private static Double ratingAverage(ResultSet rs) throws SQLException {
        var value = rs.getBigDecimal("rating_average");
        return value == null ? null : value.doubleValue();
    }

    private static Money money(Long amount) {
        return amount == null ? null : Money.eur(amount);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
