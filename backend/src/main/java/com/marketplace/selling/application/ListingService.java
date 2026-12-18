package com.marketplace.selling.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import com.marketplace.selling.domain.AuctionRow;
import com.marketplace.selling.domain.AuctionTerms;
import com.marketplace.selling.domain.CategoryRef;
import com.marketplace.selling.domain.Condition;
import com.marketplace.selling.domain.ListingImageRow;
import com.marketplace.selling.domain.ListingQuery;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.selling.domain.ListingRow;
import com.marketplace.selling.domain.ListingStatus;
import com.marketplace.selling.domain.MediaUploadRow;
import com.marketplace.selling.domain.SaleMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Listing authoring, publication and image use cases (FR-501..FR-513).
 */
@Service
public class ListingService {

    private static final long MIN_PRICE_MINOR = 100L;
    private static final long MAX_PRICE_MINOR = 100_000_000L;
    private static final long MAX_INCREMENT_MINOR = 100_000L;
    private static final int MAX_IMAGES = 8;
    private static final long HOUR_SECONDS = 3_600L;
    private static final long MAX_AUCTION_SECONDS = 30L * 24L * HOUR_SECONDS;

    private final ListingRepository repository;
    private final MediaService mediaService;
    private final ClockPort clock;
    private final ObjectMapper objectMapper;
    private final MetricRecorder metrics;

    public ListingService(ListingRepository repository, MediaService mediaService, ClockPort clock,
            ObjectMapper objectMapper, MetricRecorder metrics) {
        this.repository = repository;
        this.mediaService = mediaService;
        this.clock = clock;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    /**
     * Creates a draft (FR-501).
     *
     * @param actor seller
     * @param command draft fields
     * @return created listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> create(CurrentUser actor, ListingDraftCommand command) {
        Optional<DomainError> forbidden = requireSeller(actor);
        if (forbidden.isPresent()) {
            return Result.err(forbidden.orElseThrow());
        }
        Instant now = clock.now();
        Result<ValidatedDraft> validated = validate(command, now);
        if (!validated.isOk()) {
            return Result.err(validated.failure().orElseThrow());
        }
        ValidatedDraft draft = validated.successValue().orElseThrow();
        UUID id = repository.insertListing(actor.id(), draft.category().id(), draft.title(), draft.description(),
                draft.condition().name(), draft.saleMode().name(), draft.price(), now);
        if (draft.saleMode() == SaleMode.AUCTION) {
            AuctionTerms terms = draft.auction();
            repository.insertAuction(id, terms.startPrice(), terms.reservePrice(), terms.buyNowPrice(),
                    terms.minimumIncrement(), now, terms.endsAt(), "SCHEDULED", now);
        }
        return view(id);
    }

    /**
     * Updates a draft or active listing (FR-502, FR-510, RULE-507/508).
     *
     * @param actor owner
     * @param id listing id
     * @param version expected version
     * @param command draft fields
     * @return updated listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> update(CurrentUser actor, UUID id, int version,
            ListingDraftCommand command) {
        Optional<AuctionRow> lockedAuction = repository.findAuctionForUpdate(id);
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow old = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, old);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!List.of("DRAFT", "ACTIVE").contains(old.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Only draft or active listings can be edited");
        }
        if (old.version() != version) {
            return versionConflict();
        }
        Instant now = clock.now();
        Result<ValidatedDraft> validated = validate(command, now);
        if (!validated.isOk()) {
            return Result.err(validated.failure().orElseThrow());
        }
        ValidatedDraft draft = validated.successValue().orElseThrow();
        Optional<AuctionRow> oldAuction = lockedAuction;
        boolean active = "ACTIVE".equals(old.status());
        if (oldAuction.isPresent() && oldAuction.orElseThrow().bidCount() > 0
                && auctionChanged(old, draft, oldAuction.orElseThrow())) {
            return Result.err(ErrorCode.MARKETPLACE_AUCTION_TERMS_LOCKED,
                    "Auction terms are locked after the first bid");
        }
        if (active) {
            repository.insertRevision(id, repository.nextRevisionNo(id), actor.id(),
                    "Listing content updated", snapshot(old, oldAuction), now);
        }
        if (repository.updateListing(id, draft.category().id(), draft.title(), draft.description(),
                draft.condition().name(), draft.saleMode().name(), draft.price(), old.version(), now) == 0) {
            return versionConflict();
        }
        updateAuction(id, old, draft, oldAuction, active, now);
        return view(id);
    }

    private void updateAuction(UUID id, ListingRow old, ValidatedDraft draft, Optional<AuctionRow> oldAuction,
            boolean active, Instant now) {
        if (draft.saleMode() == SaleMode.FIXED_PRICE) {
            repository.deleteAuction(id);
            return;
        }
        AuctionTerms terms = draft.auction();
        if (oldAuction.isPresent()) {
            AuctionRow auction = oldAuction.orElseThrow();
            if (auction.bidCount() > 0) {
                return;
            }
            repository.updateAuction(id, terms.startPrice(), terms.reservePrice(), terms.buyNowPrice(),
                    terms.minimumIncrement(), active ? auction.startsAt() : now, terms.endsAt(),
                    active ? "OPEN" : "SCHEDULED", now);
            return;
        }
        repository.insertAuction(id, terms.startPrice(), terms.reservePrice(), terms.buyNowPrice(),
                terms.minimumIncrement(), now, terms.endsAt(), active ? "OPEN" : "SCHEDULED", now);
    }

    private boolean auctionChanged(ListingRow old, ValidatedDraft draft, AuctionRow auction) {
        if (!SaleMode.AUCTION.name().equals(old.saleMode()) || draft.saleMode() != SaleMode.AUCTION) {
            return true;
        }
        AuctionTerms terms = draft.auction();
        return !sameMoney(terms.startPrice(), auction.startPrice())
                || !sameMoney(terms.reservePrice(), auction.reservePrice())
                || !sameMoney(terms.buyNowPrice(), auction.buyNowPrice())
                || !sameMoney(terms.minimumIncrement(), auction.minimumIncrement())
                || !terms.endsAt().equals(auction.endsAt());
    }

    private static boolean sameMoney(Money left, Money right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.amountMinor() == right.amountMinor();
    }

    /**
     * Publishes a draft (FR-506, RULE-504).
     *
     * @param actor seller owner
     * @param id listing id
     * @param version expected version
     * @return active listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> publish(CurrentUser actor, UUID id, int version) {
        Optional<DomainError> forbidden = requireSeller(actor);
        if (forbidden.isPresent()) {
            return Result.err(forbidden.orElseThrow());
        }
        Optional<AuctionRow> lockedAuction = repository.findAuctionForUpdate(id);
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        if (!listing.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_OWNER, "Only the owner may publish this listing");
        }
        if (!"DRAFT".equals(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION, "Only a draft can be published");
        }
        if (listing.version() != version) {
            return versionConflict();
        }
        Instant now = clock.now();
        ListingDraftCommand command = commandOf(listing, lockedAuction);
        Result<ValidatedDraft> validated = validate(command, now);
        List<FieldViolation> prerequisites = new ArrayList<>();
        if (validated.failure().isPresent()) {
            DomainError failure = validated.failure().orElseThrow();
            if (failure.code() == ErrorCode.MARKETPLACE_INVALID_PRICE_TERMS
                    || failure.code() == ErrorCode.MARKETPLACE_INVALID_AUCTION_WINDOW) {
                return Result.err(failure);
            }
            prerequisites.addAll(failure.violations());
        }
        if (repository.countImages(id) == 0) {
            prerequisites.add(new FieldViolation("images", "at least one image is required"));
        }
        if (!prerequisites.isEmpty()) {
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_LISTING_NOT_PUBLISHABLE,
                    "The listing is not publishable", prerequisites));
        }
        ValidatedDraft draft = validated.successValue().orElseThrow();
        if (repository.updateListingStatus(id, "ACTIVE", listing.version(), now, now, null) == 0) {
            return versionConflict();
        }
        if (draft.saleMode() == SaleMode.AUCTION) {
            repository.setAuctionOpen(id, now, draft.auction().endsAt(), now);
        }
        metrics.increment(MetricName.LISTINGS_PUBLISHED_TOTAL);
        return view(id);
    }

    /**
     * Archives an active listing (FR-507, RULE-509).
     *
     * @param actor owner
     * @param id listing id
     * @param version expected version
     * @return archived listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> archive(CurrentUser actor, UUID id, int version) {
        repository.findAuctionForUpdate(id);
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, listing);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!"ACTIVE".equals(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION, "Only an active listing can be archived");
        }
        if (listing.version() != version) {
            return versionConflict();
        }
        if (repository.hasActiveOrder(id)) {
            return Result.err(ErrorCode.MARKETPLACE_LISTING_HAS_ACTIVE_ORDER,
                    "The listing has an active order");
        }
        Instant now = clock.now();
        repository.updateListingStatus(id, "ARCHIVED", listing.version(), now, null, now);
        repository.cancelAuction(id, now);
        return view(id);
    }

    /**
     * Deletes a draft without order history (FR-503, RULE-509).
     *
     * @param actor owner
     * @param id listing id
     * @return success or a business error
     */
    @Transactional
    public Result<Boolean> delete(CurrentUser actor, UUID id) {
        repository.findAuctionForUpdate(id);
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, listing);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!"DRAFT".equals(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION, "Only a draft can be deleted");
        }
        if (repository.hasAnyOrder(id)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "A listing with order history cannot be deleted");
        }
        List<ListingImageRow> images = repository.findImages(id);
        repository.deleteImages(id);
        for (ListingImageRow image : images) {
            mediaService.deleteStored(image.objectKey());
            repository.deleteMedia(image.mediaId());
        }
        repository.deleteListing(id);
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Lists the seller's own listings (FR-508).
     *
     * @param actor authenticated seller
     * @param status optional status filter
     * @param page zero-based page
     * @param size page size
     * @return page or a validation error
     */
    public Result<SellingPage<SellingViews.ListingManageView>> list(CurrentUser actor, String status, int page,
            int size) {
        if (actor == null) {
            return Result.err(ErrorCode.MARKETPLACE_UNAUTHENTICATED, "Access token is missing or invalid");
        }
        if (page < 0 || size < 1 || size > 100) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED,
                    "page must be zero or greater and size must be between 1 and 100");
        }
        String filter = status == null || status.isBlank() ? null : status;
        if (filter != null && ListingStatus.from(filter).isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, "Unknown listing status");
        }
        ListingQuery query = new ListingQuery(actor.id(), filter, page, size);
        List<SellingViews.ListingManageView> content = repository.findSellerListings(query).stream()
                .map(row -> view(row.id()).successValue().orElseThrow()).toList();
        long total = repository.countSellerListings(query);
        int pages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return Result.ok(new SellingPage<>(content, page, size, total, pages));
    }

    /**
     * Reads a listing with private fields for its owner (FR-509).
     *
     * @param actor owner
     * @param id listing id
     * @return listing or a not-found error
     */
    public Result<SellingViews.ListingManageView> manage(CurrentUser actor, UUID id) {
        Optional<ListingRow> found = repository.findListing(id);
        if (found.isEmpty() || actor == null || !found.orElseThrow().sellerId().equals(actor.id())) {
            return notFound();
        }
        return view(id);
    }

    /**
     * Attaches a ready media item (FR-505, AC-052).
     *
     * @param actor owner
     * @param id listing id
     * @param mediaId ready media
     * @param primary whether the image becomes primary
     * @return updated listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> attachImage(CurrentUser actor, UUID id, UUID mediaId,
            boolean primary) {
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, listing);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!List.of("DRAFT", "ACTIVE").contains(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Images cannot be changed in this listing state");
        }
        Optional<MediaUploadRow> media = repository.findMedia(mediaId);
        if (media.isEmpty() || !actor.id().equals(media.orElseThrow().ownerId())) {
            return Result.err(ErrorCode.MARKETPLACE_MEDIA_NOT_FOUND, "Media is not available for this listing");
        }
        if (repository.isMediaAttached(mediaId)) {
            Optional<ListingImageRow> attached = repository.findImageByMedia(id, mediaId);
            if (attached.isPresent() && primary) {
                if (attached.orElseThrow().primary()) {
                    return view(id);
                }
                recordImageRevision(listing, actor, "Primary image changed");
                repository.clearPrimary(id);
                repository.setPrimary(id, attached.orElseThrow().id());
                return view(id);
            }
            return Result.err(ErrorCode.MARKETPLACE_MEDIA_NOT_FOUND, "Media is not available for this listing");
        }
        if (!"READY".equals(media.orElseThrow().status())) {
            return Result.err(ErrorCode.MARKETPLACE_MEDIA_NOT_FOUND, "Media is not available for this listing");
        }
        int count = repository.countImages(id);
        if (count >= MAX_IMAGES) {
            return Result.err(ErrorCode.MARKETPLACE_IMAGE_LIMIT_EXCEEDED,
                    "A listing can have at most eight images");
        }
        boolean makePrimary = primary || count == 0;
        recordImageRevision(listing, actor, "Image attached");
        if (makePrimary) {
            repository.clearPrimary(id);
        }
        repository.insertImage(id, media.orElseThrow(), count, makePrimary, clock.now());
        repository.updateMediaStatus(mediaId, "ATTACHED");
        return view(id);
    }

    /**
     * Removes an attached image and promotes the next one when needed (FR-505).
     *
     * @param actor owner
     * @param id listing id
     * @param imageId image id
     * @return updated listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> removeImage(CurrentUser actor, UUID id, UUID imageId) {
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, listing);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!List.of("DRAFT", "ACTIVE").contains(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Images cannot be changed in this listing state");
        }
        List<ListingImageRow> images = repository.findImages(id);
        ListingImageRow removed = images.stream().filter(image -> image.id().equals(imageId)).findFirst()
                .orElse(null);
        if (removed == null) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Image not found");
        }
        List<ListingImageRow> remaining = images.stream().filter(image -> !image.id().equals(imageId)).toList();
        recordImageRevision(listing, actor, "Image removed");
        repository.deleteImage(id, imageId);
        rewriteImages(id, remaining, removed.primary());
        mediaService.deleteStored(removed.objectKey());
        repository.deleteMedia(removed.mediaId());
        return view(id);
    }

    /**
     * Reorders an attached image (AC-052).
     *
     * @param actor owner
     * @param id listing id
     * @param imageId image id
     * @param position target zero-based position
     * @return updated listing or a business error
     */
    @Transactional
    public Result<SellingViews.ListingManageView> reorderImage(CurrentUser actor, UUID id, UUID imageId,
            int position) {
        Optional<ListingRow> found = repository.findListingForUpdate(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        Optional<DomainError> access = requireContentAccess(actor, listing);
        if (access.isPresent()) {
            return Result.err(access.orElseThrow());
        }
        if (!List.of("DRAFT", "ACTIVE").contains(listing.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "Images cannot be changed in this listing state");
        }
        List<ListingImageRow> images = new ArrayList<>(repository.findImages(id));
        int current = -1;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).id().equals(imageId)) {
                current = i;
                break;
            }
        }
        if (current < 0) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Image not found");
        }
        if (position < 0 || position >= images.size()) {
            return Result.err(DomainError.validation("Invalid image position",
                    List.of(new FieldViolation("position", "must be an attached image position"))));
        }
        if (current == position) {
            return view(id);
        }
        ListingImageRow moved = images.remove(current);
        images.add(position, moved);
        recordImageRevision(listing, actor, "Image order changed");
        rewriteImages(id, images, false);
        return view(id);
    }

    private void rewriteImages(UUID listingId, List<ListingImageRow> images, boolean promoteFirst) {
        repository.deleteImages(listingId);
        boolean hasPrimary = images.stream().anyMatch(ListingImageRow::primary) && !promoteFirst;
        for (int i = 0; i < images.size(); i++) {
            ListingImageRow image = images.get(i);
            MediaUploadRow media = repository.findMedia(image.mediaId()).orElseThrow();
            boolean primary = hasPrimary ? image.primary() : i == 0;
            repository.insertImageWithId(image.id(), listingId, media, i, primary, clock.now());
        }
    }

    private void recordImageRevision(ListingRow listing, CurrentUser actor, String summary) {
        if (!"ACTIVE".equals(listing.status())) {
            return;
        }
        repository.insertRevision(listing.id(), repository.nextRevisionNo(listing.id()), actor.id(), summary,
                snapshot(listing, repository.findAuction(listing.id())), clock.now());
    }

    /**
     * Builds a listing response.
     *
     * @param id listing id
     * @return listing view or not found
     */
    public Result<SellingViews.ListingManageView> view(UUID id) {
        Optional<ListingRow> found = repository.findListing(id);
        if (found.isEmpty()) {
            return notFound();
        }
        ListingRow listing = found.orElseThrow();
        List<SellingViews.ImageView> images = repository.findImages(id).stream()
                .map(image -> new SellingViews.ImageView(image.id(), image.mediaId(),
                        MediaService.contentUrl(image.mediaId()), image.primary(), image.width(),
                        image.height()))
                .toList();
        Optional<AuctionRow> auction = repository.findAuction(id);
        SellingViews.AuctionView auctionView = auction.map(row -> new SellingViews.AuctionView(
                row.startPrice(), row.reservePrice(), row.buyNowPrice(), row.minimumIncrement(), row.endsAt(),
                row.status(), null, row.bidCount())).orElse(null);
        return Result.ok(new SellingViews.ListingManageView(listing.id(), listing.status(), listing.version(),
                listing.title(), listing.description(),
                new SellingViews.CategoryView(listing.categoryId(), listing.categorySlug(),
                        listing.categoryName()),
                listing.condition(), listing.saleMode(), listing.price(), auctionView, images,
                listing.publishedAt(), listing.archivedAt(), listing.suspendedReasonCode(),
                listing.createdAt(), listing.updatedAt()));
    }

    private Result<ValidatedDraft> validate(ListingDraftCommand command, Instant now) {
        List<FieldViolation> content = new ArrayList<>();
        String title = command == null || command.title() == null ? "" : command.title().trim();
        String description = command == null || command.description() == null ? ""
                : command.description().trim();
        if (title.length() < 5 || title.length() > 120) {
            content.add(new FieldViolation("title", "must be between 5 and 120 characters"));
        }
        if (description.length() < 20 || description.length() > 4000) {
            content.add(new FieldViolation("description", "must be between 20 and 4000 characters"));
        }
        if (description.contains("<") || description.contains(">")) {
            content.add(new FieldViolation("description", "must be plain text without HTML"));
        }
        CategoryRef category = null;
        if (command == null || command.categoryId() == null) {
            content.add(new FieldViolation("categoryId", "is required"));
        } else {
            Optional<CategoryRef> found = repository.findCategory(command.categoryId());
            if (found.isEmpty() || !found.orElseThrow().active()) {
                content.add(new FieldViolation("categoryId", "must be an active category"));
            } else {
                category = found.orElseThrow();
            }
        }
        Condition condition = command == null ? null : Condition.from(command.condition()).orElse(null);
        if (condition == null) {
            content.add(new FieldViolation("condition", "must be NEW, LIKE_NEW, GOOD, FAIR or FOR_PARTS"));
        }
        SaleMode saleMode = command == null ? null : SaleMode.from(command.saleMode()).orElse(null);
        if (saleMode == null) {
            content.add(new FieldViolation("saleMode", "must be FIXED_PRICE or AUCTION"));
        }
        if (!content.isEmpty()) {
            return Result.err(DomainError.validation("Invalid listing", content));
        }
        if (saleMode == SaleMode.FIXED_PRICE) {
            if (command.price() == null || command.price().amountMinor() < MIN_PRICE_MINOR
                    || command.price().amountMinor() > MAX_PRICE_MINOR) {
                return Result.err(priceError(new FieldViolation("price", "must be between 1.00 and 1000000.00 EUR")));
            }
            return Result.ok(new ValidatedDraft(title, description, category, condition, saleMode,
                    command.price(), null));
        }
        ListingDraftCommand.AuctionInput input = command.auction();
        if (input == null || input.startPrice() == null || input.minimumIncrement() == null) {
            return Result.err(priceError(new FieldViolation("auction", "auction terms are required")));
        }
        List<FieldViolation> price = new ArrayList<>();
        long start = input.startPrice().amountMinor();
        long increment = input.minimumIncrement().amountMinor();
        if (start < 1 || start > MAX_PRICE_MINOR) {
            price.add(new FieldViolation("auction.startPrice", "must be between 0.01 and 1000000.00 EUR"));
        }
        if (increment < 1 || increment > MAX_INCREMENT_MINOR) {
            price.add(new FieldViolation("auction.minimumIncrement", "must be between 0.01 and 1000.00 EUR"));
        }
        if (input.reservePrice() != null && input.reservePrice().amountMinor() < start) {
            price.add(new FieldViolation("auction.reservePrice", "must be at least the start price"));
        }
        if (input.reservePrice() != null && input.reservePrice().amountMinor() > MAX_PRICE_MINOR) {
            price.add(new FieldViolation("auction.reservePrice", "must be at most 1000000.00 EUR"));
        }
        if (input.buyNowPrice() != null) {
            long buyNow = input.buyNowPrice().amountMinor();
            if (buyNow < start + increment) {
                price.add(new FieldViolation("auction.buyNowPrice",
                        "must be at least start price plus minimum increment"));
            }
            if (buyNow > MAX_PRICE_MINOR) {
                price.add(new FieldViolation("auction.buyNowPrice", "must be at most 1000000.00 EUR"));
            }
            if (input.reservePrice() != null && buyNow < input.reservePrice().amountMinor()) {
                price.add(new FieldViolation("auction.buyNowPrice", "must be at least the reserve price"));
            }
        }
        if (!price.isEmpty()) {
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_INVALID_PRICE_TERMS,
                    "Invalid auction price terms", price));
        }
        if (input.endsAt() == null || input.endsAt().isBefore(now.plusSeconds(HOUR_SECONDS))
                || input.endsAt().isAfter(now.plusSeconds(MAX_AUCTION_SECONDS))) {
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_INVALID_AUCTION_WINDOW,
                    "Auction end must be between one hour and thirty days from now",
                    List.of(new FieldViolation("auction.endsAt", "must be 1 hour to 30 days from now"))));
        }
        return Result.ok(new ValidatedDraft(title, description, category, condition, saleMode, null,
                new AuctionTerms(input.startPrice(), input.reservePrice(), input.buyNowPrice(),
                        input.minimumIncrement(), input.endsAt())));
    }

    private static DomainError priceError(FieldViolation violation) {
        return new DomainError(ErrorCode.MARKETPLACE_INVALID_PRICE_TERMS, "Invalid price terms",
                List.of(violation));
    }

    private ListingDraftCommand commandOf(ListingRow listing, Optional<AuctionRow> auction) {
        ListingDraftCommand.AuctionInput input = auction.map(row -> new ListingDraftCommand.AuctionInput(
                row.startPrice(), row.reservePrice(), row.buyNowPrice(), row.minimumIncrement(), row.endsAt()))
                .orElse(null);
        return new ListingDraftCommand(listing.title(), listing.description(), listing.categoryId(),
                listing.condition(), listing.saleMode(), listing.price(), input);
    }

    private String snapshot(ListingRow listing, Optional<AuctionRow> auction) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", listing.id().toString());
        snapshot.put("sellerId", listing.sellerId().toString());
        snapshot.put("status", listing.status());
        snapshot.put("version", listing.version());
        snapshot.put("title", listing.title());
        snapshot.put("description", listing.description());
        snapshot.put("categoryId", listing.categoryId().toString());
        snapshot.put("condition", listing.condition());
        snapshot.put("saleMode", listing.saleMode());
        snapshot.put("priceMinor", listing.price() == null ? null : listing.price().amountMinor());
        List<Map<String, Object>> images = new ArrayList<>();
        for (ListingImageRow image : repository.findImages(listing.id())) {
            Map<String, Object> imageSnapshot = new LinkedHashMap<>();
            imageSnapshot.put("id", image.id().toString());
            imageSnapshot.put("mediaId", image.mediaId().toString());
            imageSnapshot.put("position", image.position());
            imageSnapshot.put("primary", image.primary());
            imageSnapshot.put("width", image.width());
            imageSnapshot.put("height", image.height());
            images.add(imageSnapshot);
        }
        snapshot.put("images", images);
        auction.ifPresent(row -> {
            snapshot.put("auctionStartPriceMinor", row.startPrice().amountMinor());
            snapshot.put("auctionReservePriceMinor",
                    row.reservePrice() == null ? null : row.reservePrice().amountMinor());
            snapshot.put("auctionBuyNowPriceMinor",
                    row.buyNowPrice() == null ? null : row.buyNowPrice().amountMinor());
            snapshot.put("auctionMinimumIncrementMinor", row.minimumIncrement().amountMinor());
            snapshot.put("auctionStartsAt", row.startsAt().toString());
            snapshot.put("auctionEndsAt", row.endsAt().toString());
            snapshot.put("auctionStatus", row.status());
            snapshot.put("auctionBidCount", row.bidCount());
        });
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (RuntimeException ex) {
            return "{}";
        }
    }

    private Optional<DomainError> requireSeller(CurrentUser actor) {
        if (actor == null) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"));
        }
        if (!actor.roles().contains("SELLER")) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN, "Seller capability is required"));
        }
        return Optional.empty();
    }

    private Optional<DomainError> requireContentAccess(CurrentUser actor, ListingRow listing) {
        if (actor == null) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"));
        }
        if (!actor.id().equals(listing.sellerId())) {
            if (actor.roles().contains("SELLER") || actor.roles().contains("ADMIN")
                    || actor.roles().contains("MODERATOR")) {
                return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_NOT_OWNER,
                        "Only the owner may change this listing"));
            }
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN, "Seller capability is required"));
        }
        if (!actor.roles().contains("SELLER")) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN, "Seller capability is required"));
        }
        return Optional.empty();
    }

    private static <T> Result<T> notFound() {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");
    }

    private static Result<SellingViews.ListingManageView> versionConflict() {
        return Result.err(ErrorCode.MARKETPLACE_VERSION_CONFLICT, "The listing was changed by another request");
    }

    private record ValidatedDraft(String title, String description, CategoryRef category, Condition condition,
            SaleMode saleMode, Money price, AuctionTerms auction) {
    }
}
