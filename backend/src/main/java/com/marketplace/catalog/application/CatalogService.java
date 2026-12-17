package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.CatalogListing;
import com.marketplace.catalog.domain.CatalogQuery;
import com.marketplace.catalog.domain.CatalogRepository;
import com.marketplace.catalog.domain.CommentRepository;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anonymous catalog search and listing detail use cases (FR-601..FR-609).
 */
@Service
public class CatalogService {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final int DETAIL_COMMENT_PREVIEW = 3;
    private static final int MAX_KEYWORD_LENGTH = 200;
    private static final Set<String> SORTS = Set.of("newest", "ending_soon", "price_asc", "price_desc");
    private static final Set<String> SALE_MODES = Set.of("FIXED_PRICE", "AUCTION");
    private static final Set<String> PUBLIC_STATUSES = Set.of("ACTIVE", "SOLD", "EXPIRED");

    private final CatalogRepository repository;
    private final CommentRepository commentRepository;
    private final ClockPort clock;

    public CatalogService(CatalogRepository repository, CommentRepository commentRepository, ClockPort clock) {
        this.repository = repository;
        this.commentRepository = commentRepository;
        this.clock = clock;
    }

    /**
     * Searches public listings (FR-601..FR-605).
     *
     * @param keyword raw keyword
     * @param category raw category slug
     * @param saleMode raw sale mode
     * @param minPrice raw minimum price in minor units
     * @param maxPrice raw maximum price in minor units
     * @param postedFrom raw inclusive lower publication date
     * @param postedTo raw inclusive upper publication date
     * @param sort raw sort key
     * @param page raw zero-based page
     * @param size raw page size
     * @return page of cards or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<CatalogPage<CatalogViews.CardView>> search(String keyword, String category, String saleMode,
            String minPrice, String maxPrice, String postedFrom, String postedTo, String sort, String page,
            String size) {
        Parsed parsed = parse(keyword, category, saleMode, minPrice, maxPrice, postedFrom, postedTo, sort,
                page, size);
        if (parsed.error().isPresent()) {
            return Result.err(parsed.error().orElseThrow());
        }
        CatalogQuery query = parsed.query().orElseThrow();
        long total = repository.count(query);
        Instant now = clock.now();
        List<CatalogViews.CardView> cards = repository.search(query).stream()
                .map(row -> card(row, now)).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) query.size());
        return Result.ok(new CatalogPage<>(cards, query.page(), query.size(), total, totalPages));
    }

    /**
     * Loads a public listing detail (FR-604, FR-606, FR-607).
     *
     * @param actor optional caller
     * @param id listing id
     * @return detail or not-found
     */
    @Transactional(readOnly = true)
    public Result<CatalogViews.DetailView> detail(CurrentUser actor, UUID id) {
        Optional<CatalogListing> found = repository.findListing(id);
        if (found.isEmpty()) {
            return notFound();
        }
        CatalogListing row = found.orElseThrow();
        boolean owner = actor != null && actor.id().equals(row.sellerId());
        if (!PUBLIC_STATUSES.contains(row.status()) && !owner) {
            return notFound();
        }
        Instant now = clock.now();
        List<CatalogViews.ImageView> images = repository.findImages(id).stream()
                .map(image -> new CatalogViews.ImageView(image.id(), image.mediaId(),
                        "/api/v1/media/" + image.mediaId() + "/content", image.primary(), image.width(),
                        image.height()))
                .toList();
        boolean publicListing = PUBLIC_STATUSES.contains(row.status());
        boolean active = "ACTIVE".equals(row.status());
        boolean otherUser = actor != null && !owner;
        boolean auctionOpen = "OPEN".equals(row.auctionStatus())
                && (row.endsAt() == null || now.isBefore(row.endsAt()));
        boolean canBid = active && otherUser && "AUCTION".equals(row.saleMode()) && auctionOpen;
        boolean canBuyNow = active && otherUser && ("FIXED_PRICE".equals(row.saleMode())
                ? row.price() != null
                : row.buyNowPrice() != null && auctionOpen);
        List<CommentViews.CommentView> comments = publicListing
                ? commentRepository.findVisible(id, DETAIL_COMMENT_PREVIEW, 0).stream()
                        .map(comment -> CommentAssembler.view(comment, actor, now)).toList()
                : List.of();
        int commentCount = publicListing ? row.commentCount() : 0;
        return Result.ok(new CatalogViews.DetailView(row.id(), row.title(), row.description(), row.condition(),
                row.status(), row.saleMode(), row.price(), currentBid(row), row.bidCount(), row.endsAt(),
                remaining(row.endsAt(), now), row.publishedAt(), rating(row), commentCount,
                reserveMet(row), seller(row), category(row), images, auction(row), comments, canBid,
                canBuyNow));
    }

    private Parsed parse(String keyword, String category, String saleMode, String minPrice, String maxPrice,
            String postedFrom, String postedTo, String sort, String page, String size) {
        String cleanedKeyword = trimToNull(keyword);
        if (cleanedKeyword != null && cleanedKeyword.length() > MAX_KEYWORD_LENGTH) {
            return Parsed.error("Keyword is too long");
        }
        if (cleanedKeyword != null && cleanedKeyword.length() < 2) {
            cleanedKeyword = null;
        }
        String cleanedCategory = trimToNull(category);
        if (cleanedCategory != null && !repository.categoryExists(cleanedCategory)) {
            return Parsed.error("Unknown category");
        }
        String cleanedSaleMode = trimToNull(saleMode);
        if (cleanedSaleMode != null && !SALE_MODES.contains(cleanedSaleMode)) {
            return Parsed.error("Unknown sale mode");
        }
        Long minimum;
        Long maximum;
        try {
            minimum = parsePrice(minPrice);
            maximum = parsePrice(maxPrice);
        } catch (NumberFormatException ex) {
            return Parsed.error("Price filter must be a non-negative integer");
        }
        if (minimum != null && minimum < 0 || maximum != null && maximum < 0) {
            return Parsed.error("Price filter must be a non-negative integer");
        }
        if (minimum != null && maximum != null && minimum > maximum) {
            return Parsed.error("Minimum price is greater than maximum price");
        }
        LocalDate fromDate;
        LocalDate toDate;
        try {
            fromDate = parseDate(postedFrom);
            toDate = parseDate(postedTo);
        } catch (DateTimeParseException ex) {
            return Parsed.error("Publication date must be an ISO date");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            return Parsed.error("postedFrom is later than postedTo");
        }
        String cleanedSort = trimToNull(sort);
        if (cleanedSort == null) {
            cleanedSort = "newest";
        }
        if (!SORTS.contains(cleanedSort)) {
            return Parsed.error("Unknown sort value");
        }
        int pageNumber;
        int pageSize;
        try {
            pageNumber = page == null || page.isBlank() ? 0 : Integer.parseInt(page);
            pageSize = size == null || size.isBlank() ? DEFAULT_SIZE : Integer.parseInt(size);
        } catch (NumberFormatException ex) {
            return Parsed.error("Pagination values must be integers");
        }
        if (pageNumber < 0 || pageSize <= 0) {
            return Parsed.error("Pagination values are out of range");
        }
        pageSize = Math.min(pageSize, MAX_SIZE);
        Instant from = fromDate == null ? null : fromDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant to = toDate == null ? null
                : toDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1);
        return Parsed.ok(new CatalogQuery(cleanedKeyword, cleanedCategory, cleanedSaleMode, minimum, maximum,
                from, to, cleanedSort, pageNumber, pageSize));
    }

    private CatalogViews.CardView card(CatalogListing row, Instant now) {
        return new CatalogViews.CardView(row.id(), row.title(), primaryImage(row), row.saleMode(),
                row.price(), currentBid(row), row.bidCount(), row.endsAt(), remaining(row.endsAt(), now),
                row.publishedAt(), rating(row), row.commentCount(), reserveMet(row), seller(row),
                category(row));
    }

    private static Money currentBid(CatalogListing row) {
        if (!"AUCTION".equals(row.saleMode())) {
            return null;
        }
        // A closed auction reports the price it sold at, which can be a buy-now price above the last bid.
        return row.finalPrice() != null || row.bidCount() > 0 ? row.currentPrice() : null;
    }

    private static boolean reserveMet(CatalogListing row) {
        if (!"AUCTION".equals(row.saleMode())) {
            return true;
        }
        if (row.reservePrice() == null) {
            return true;
        }
        return row.currentPrice() != null
                && row.currentPrice().amountMinor() >= row.reservePrice().amountMinor();
    }

    private static CatalogViews.RatingView rating(CatalogListing row) {
        return row.ratingCount() == 0 || row.ratingAverage() == null ? null
                : new CatalogViews.RatingView(row.ratingAverage(), row.ratingCount());
    }

    private static Long remaining(Instant endsAt, Instant now) {
        if (endsAt == null) {
            return null;
        }
        return Math.max(0L, Duration.between(now, endsAt).getSeconds());
    }

    private static String primaryImage(CatalogListing row) {
        return row.primaryMediaId() == null ? null : "/api/v1/media/" + row.primaryMediaId() + "/content";
    }

    private static CatalogViews.SellerView seller(CatalogListing row) {
        // A suspended seller must never leak contact details even when sharing is enabled (RULE-404).
        CatalogViews.ContactView contact = row.contactSharingEnabled()
                && "ACTIVE".equals(row.sellerStatus())
                ? new CatalogViews.ContactView(row.sellerEmail(), row.sellerPhone()) : null;
        return new CatalogViews.SellerView(row.sellerId(), row.sellerDisplayName(), row.sellerCity(), contact);
    }

    private static CatalogViews.CategoryView category(CatalogListing row) {
        return new CatalogViews.CategoryView(row.categoryId(), row.categorySlug(), row.categoryName());
    }

    private static CatalogViews.AuctionView auction(CatalogListing row) {
        if (!"AUCTION".equals(row.saleMode()) || row.startPrice() == null) {
            return null;
        }
        return new CatalogViews.AuctionView(row.startPrice(), row.buyNowPrice(),
                row.minimumIncrement(), row.endsAt(), row.auctionStatus(), currentBid(row), row.bidCount());
    }

    private static Result<CatalogViews.DetailView> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
    }

    private static Long parsePrice(String value) {
        String cleaned = trimToNull(value);
        return cleaned == null ? null : Long.valueOf(cleaned);
    }

    private static LocalDate parseDate(String value) {
        String cleaned = trimToNull(value);
        return cleaned == null ? null : LocalDate.parse(cleaned);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.trim();
        return cleaned.isEmpty() ? null : cleaned;
    }

    private record Parsed(Optional<CatalogQuery> query, Optional<DomainError> error) {

        static Parsed ok(CatalogQuery query) {
            return new Parsed(Optional.of(query), Optional.empty());
        }

        static Parsed error(String message) {
            return new Parsed(Optional.empty(), Optional.of(DomainError.of(
                    ErrorCode.MARKETPLACE_INVALID_FILTER, message)));
        }
    }
}
