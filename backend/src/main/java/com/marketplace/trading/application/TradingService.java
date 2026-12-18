package com.marketplace.trading.application;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Money;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import com.marketplace.trading.domain.ListingOrderInfo;
import com.marketplace.trading.domain.OrderRepository;
import com.marketplace.trading.domain.OrderRow;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Order, simulated payment, ledger and rating use cases (FR-801..FR-813).
 */
@Service
public class TradingService {

    private static final Duration PAYMENT_WINDOW = Duration.ofHours(48);
    private static final Duration AUTO_COMPLETE_AFTER = Duration.ofDays(14);
    private static final int MAX_SIZE = 100;
    private static final Set<String> STATUSES = Set.of("AWAITING_PAYMENT", "PAID", "COMPLETED",
            "CANCELLED", "EXPIRED");

    private final OrderRepository repository;
    private final ClockPort clock;
    private final MetricRecorder metrics;

    public TradingService(OrderRepository repository, ClockPort clock, MetricRecorder metrics) {
        this.repository = repository;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Creates a buy-now order for a fixed-price listing or an auction buy-now (FR-801, FR-810, FR-813).
     *
     * @param actor authenticated buyer
     * @param listingId listing to buy
     * @return the created order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> create(CurrentUser actor, UUID listingId) {
        if (listingId == null) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "listingId is required");
        }
        Optional<ListingOrderInfo> found = repository.findListing(listingId);
        if (found.isEmpty() || !"ACTIVE".equals(found.get().status())) {
            return "SOLD".equals(found.map(ListingOrderInfo::status).orElse(null))
                    ? Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold")
                    : notFound("Listing not found");
        }
        ListingOrderInfo listing = found.orElseThrow();
        if (listing.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_PURCHASE, "You cannot buy your own listing");
        }
        if (repository.hasActiveOrder(listingId)) {
            return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
        }
        Money price = "FIXED_PRICE".equals(listing.saleMode()) ? listing.price() : listing.buyNowPrice();
        if (price == null) {
            return Result.err(ErrorCode.MARKETPLACE_BUY_NOW_UNAVAILABLE,
                    "Buy now is not available for this listing");
        }
        Instant now = clock.now();
        UUID orderId = UUID.randomUUID();
        try {
            repository.insertOrder(orderId, listing.listingId(), actor.id(), listing.sellerId(), "BUY_NOW",
                    listing.saleMode(), price.amountMinor(), 0L, price.amountMinor(),
                    now.plus(PAYMENT_WINDOW), now);
            if (!repository.markListingSold(listing.listingId(), now)) {
                repository.deleteOrder(orderId);
                return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
            }
        } catch (DataIntegrityViolationException ex) {
            return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
        }
        return view(actor, orderId);
    }

    /**
     * Creates an auction-win order for FEAT-007's close handler (FR-802).
     *
     * @param listingId auction listing
     * @param buyerId winning bidder
     * @param winningAmount winning amount
     * @return the created order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> createAuctionWin(UUID listingId, UUID buyerId,
            Money winningAmount) {
        Optional<ListingOrderInfo> found = repository.findListing(listingId);
        if (found.isEmpty()) {
            return notFound("Listing not found");
        }
        ListingOrderInfo listing = found.orElseThrow();
        if (listing.sellerId().equals(buyerId)) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_PURCHASE, "You cannot buy your own listing");
        }
        if (repository.hasActiveOrder(listingId)) {
            return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
        }
        Instant now = clock.now();
        UUID orderId = UUID.randomUUID();
        try {
            repository.insertOrder(orderId, listingId, buyerId, listing.sellerId(), "AUCTION_WIN", "AUCTION",
                    winningAmount.amountMinor(), 0L, winningAmount.amountMinor(), now.plus(PAYMENT_WINDOW), now);
            if (!repository.markListingSold(listingId, now)) {
                repository.deleteOrder(orderId);
                return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
            }
        } catch (DataIntegrityViolationException ex) {
            return Result.err(ErrorCode.MARKETPLACE_ALREADY_SOLD, "This listing has already been sold");
        }
        return repository.findOrder(orderId)
                .map(row -> Result.ok(toView(row, buyerId, false)))
                .orElseGet(() -> notFound("Order not found"));
    }

    /**
     * Lists the caller's purchases or sales (FR-808).
     *
     * @param actor authenticated user
     * @param role buyer or seller
     * @param status optional status filter
     * @param page zero-based page
     * @param size page size
     * @return page of summaries or an invalid-filter error
     */
    @Transactional(readOnly = true)
    public Result<TradingPage<TradingViews.OrderSummary>> list(CurrentUser actor, String role, String status,
            int page, int size) {
        String cleanedRole = role == null || role.isBlank() ? "buyer" : role.trim();
        if (!cleanedRole.equals("buyer") && !cleanedRole.equals("seller")) {
            return invalidFilter("role must be buyer or seller");
        }
        String cleanedStatus = status == null || status.isBlank() ? null : status.trim();
        if (cleanedStatus != null && !STATUSES.contains(cleanedStatus)) {
            return invalidFilter("Unknown order status");
        }
        if (page < 0 || size <= 0) {
            return invalidFilter("Pagination values are out of range");
        }
        int pageSize = Math.min(size, MAX_SIZE);
        if (page > Integer.MAX_VALUE / pageSize) {
            return invalidFilter("Pagination values are out of range");
        }
        boolean seller = cleanedRole.equals("seller");
        long total = repository.countOrders(actor.id(), seller, cleanedStatus);
        List<TradingViews.OrderSummary> content = repository
                .listOrders(actor.id(), seller, cleanedStatus, pageSize, page * pageSize).stream()
                .map(row -> summary(row, seller)).toList();
        int totalPages = total == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        return Result.ok(new TradingPage<>(content, page, pageSize, total, totalPages));
    }

    /**
     * Loads one order for a participant or administrator (FR-808, FR-809).
     *
     * @param actor authenticated user
     * @param orderId order id
     * @return order detail or not-found
     */
    @Transactional(readOnly = true)
    public Result<TradingViews.OrderView> detail(CurrentUser actor, UUID orderId) {
        Optional<OrderRow> found = repository.findOrder(orderId);
        if (found.isEmpty()) {
            return notFound("Order not found");
        }
        OrderRow order = found.orElseThrow();
        boolean buyer = order.buyerId().equals(actor.id());
        boolean seller = order.sellerId().equals(actor.id());
        boolean admin = actor.roles().contains("ADMIN");
        if (!buyer && !seller && !admin) {
            return notFound("Order not found");
        }
        return Result.ok(toView(order, actor.id(), admin));
    }

    /**
     * Captures a simulated payment and writes the double-entry ledger (FR-804, FR-809).
     *
     * @param actor authenticated buyer
     * @param orderId order id
     * @return paid order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> pay(CurrentUser actor, UUID orderId) {
        Optional<OrderRow> found = repository.findOrder(orderId);
        if (found.isEmpty()) {
            return notFound("Order not found");
        }
        OrderRow order = found.orElseThrow();
        if (order.sellerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_PURCHASE, "You cannot pay for your own listing");
        }
        if (!order.buyerId().equals(actor.id())) {
            return notFound("Order not found");
        }
        if ("PAID".equals(order.status()) || "COMPLETED".equals(order.status())) {
            return Result.ok(toView(order, actor.id(), false));
        }
        Instant now = clock.now();
        if ("EXPIRED".equals(order.status()) || now.isAfter(order.paymentDueAt())) {
            return Result.err(ErrorCode.MARKETPLACE_PAYMENT_WINDOW_CLOSED,
                    "The payment window has closed");
        }
        if (!"AWAITING_PAYMENT".equals(order.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order can no longer be paid");
        }
        boolean updated = repository.updateStatus(order.id(), "AWAITING_PAYMENT", "PAID", now, null, null,
                null);
        if (!updated) {
            OrderRow current = repository.findOrder(order.id()).orElse(order);
            if ("PAID".equals(current.status()) || "COMPLETED".equals(current.status())) {
                return Result.ok(toView(current, actor.id(), false));
            }
            if ("EXPIRED".equals(current.status()) || now.isAfter(current.paymentDueAt())) {
                return Result.err(ErrorCode.MARKETPLACE_PAYMENT_WINDOW_CLOSED,
                        "The payment window has closed");
            }
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order can no longer be paid");
        }
        repository.insertPayment(order.id(), UUID.randomUUID().toString(), order.total().amountMinor(), now);
        repository.insertLedger(order.id(), "BUYER", "DEBIT", order.total().amountMinor());
        repository.insertLedger(order.id(), "SELLER", "CREDIT", order.total().amountMinor());
        metrics.increment(MetricName.ORDERS_PAID_TOTAL);
        return view(actor, order.id());
    }

    /**
     * Cancels an unpaid order and releases the listing (FR-805).
     *
     * @param actor authenticated buyer
     * @param orderId order id
     * @return cancelled order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> cancel(CurrentUser actor, UUID orderId) {
        Optional<OrderRow> found = repository.findOrder(orderId);
        if (found.isEmpty() || !found.get().buyerId().equals(actor.id())) {
            return notFound("Order not found");
        }
        OrderRow order = found.orElseThrow();
        if (!"AWAITING_PAYMENT".equals(order.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order can no longer be cancelled");
        }
        Instant now = clock.now();
        boolean updated = repository.updateStatus(order.id(), "AWAITING_PAYMENT", "CANCELLED", null, null,
                now, "BUYER_CANCELLED");
        if (!updated) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order can no longer be cancelled");
        }
        repository.restoreListing(order.listingId(), "AUCTION".equals(order.saleMode()), now);
        return view(actor, order.id());
    }

    /**
     * Confirms receipt and completes an order (FR-807).
     *
     * @param actor authenticated buyer
     * @param orderId order id
     * @return completed order or a business error
     */
    @Transactional
    public Result<TradingViews.OrderView> confirm(CurrentUser actor, UUID orderId) {
        Optional<OrderRow> found = repository.findOrder(orderId);
        if (found.isEmpty() || !found.get().buyerId().equals(actor.id())) {
            return notFound("Order not found");
        }
        OrderRow order = found.orElseThrow();
        if ("COMPLETED".equals(order.status())) {
            return Result.ok(toView(order, actor.id(), false));
        }
        if (!"PAID".equals(order.status())) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order cannot be completed yet");
        }
        boolean updated = repository.updateStatus(order.id(), "PAID", "COMPLETED", null, clock.now(), null,
                null);
        if (!updated) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "This order cannot be completed yet");
        }
        return view(actor, order.id());
    }

    /**
     * Rates one completed order exactly once (FR-811, FR-812).
     *
     * @param actor authenticated buyer
     * @param orderId order id
     * @param stars 1..5
     * @return rating or a business error
     */
    @Transactional
    public Result<TradingViews.RatingResponse> rate(CurrentUser actor, UUID orderId, Integer stars) {
        if (stars == null || stars < 1 || stars > 5) {
            return Result.err(DomainError.validation("Stars must be between 1 and 5",
                    List.of(new FieldViolation("stars", "must be between 1 and 5"))));
        }
        Optional<OrderRow> found = repository.findOrder(orderId);
        if (found.isEmpty()) {
            return notFound("Order not found");
        }
        OrderRow order = found.orElseThrow();
        if (!order.buyerId().equals(actor.id())) {
            return Result.err(ErrorCode.MARKETPLACE_FORBIDDEN, "Only the buyer can rate this order");
        }
        if (!"COMPLETED".equals(order.status())) {
            return Result.err(ErrorCode.MARKETPLACE_RATING_NOT_ALLOWED,
                    "You can rate this order after you confirm receipt");
        }
        if (repository.findRating(orderId).isPresent()) {
            return Result.err(ErrorCode.MARKETPLACE_DUPLICATE_RATING, "This order has already been rated");
        }
        Instant now = clock.now();
        try {
            repository.insertRating(orderId, order.listingId(), actor.id(), stars, now);
        } catch (DataIntegrityViolationException ex) {
            return Result.err(ErrorCode.MARKETPLACE_DUPLICATE_RATING, "This order has already been rated");
        }
        metrics.increment(MetricName.RATINGS_TOTAL);
        metrics.add(MetricName.RATING_SCORE_TOTAL, stars);
        return Result.ok(new TradingViews.RatingResponse(orderId, order.listingId(), stars, now));
    }

    /**
     * Expires unpaid orders whose payment window has closed (FR-806, AC-095).
     *
     * @return number of orders transitioned
     */
    @Transactional
    public int expireOrders() {
        Instant now = clock.now();
        int expired = 0;
        for (UUID orderId : repository.findExpiredOrderIds(now, 100)) {
            Optional<OrderRow> found = repository.findOrder(orderId);
            if (found.isEmpty()) {
                continue;
            }
            OrderRow order = found.orElseThrow();
            if (repository.updateStatus(order.id(), "AWAITING_PAYMENT", "EXPIRED", null, null, null, null)) {
                repository.restoreListing(order.listingId(), "AUCTION".equals(order.saleMode()), now);
                expired++;
            }
        }
        return expired;
    }

    /**
     * Completes paid orders 14 days after payment (FR-807, AC-097).
     *
     * @return number of orders completed
     */
    @Transactional
    public int autoCompleteOrders() {
        Instant cutoff = clock.now().minus(AUTO_COMPLETE_AFTER);
        int completed = 0;
        for (UUID orderId : repository.findCompletableOrderIds(cutoff, 100)) {
            if (repository.updateStatus(orderId, "PAID", "COMPLETED", null, clock.now(), null, null)) {
                completed++;
            }
        }
        return completed;
    }

    private Result<TradingViews.OrderView> view(CurrentUser actor, UUID orderId) {
        return repository.findOrder(orderId)
                .map(row -> Result.ok(toView(row, actor.id(), false)))
                .orElseGet(() -> notFound("Order not found"));
    }

    private TradingViews.OrderView toView(OrderRow row, UUID viewerId, boolean admin) {
        boolean paid = "PAID".equals(row.status()) || "COMPLETED".equals(row.status());
        TradingViews.ContactView contact = null;
        if (paid && !admin) {
            if (row.buyerId().equals(viewerId) && "ACTIVE".equals(row.sellerStatus())) {
                contact = new TradingViews.ContactView(row.sellerEmail(), row.sellerPhone());
            } else if (row.sellerId().equals(viewerId) && "ACTIVE".equals(row.buyerStatus())) {
                contact = new TradingViews.ContactView(row.buyerEmail(), row.buyerPhone());
            }
        }
        boolean canRate = row.buyerId().equals(viewerId) && "COMPLETED".equals(row.status())
                && row.rating() == null;
        TradingViews.PaymentView payment = row.payment() == null ? null
                : new TradingViews.PaymentView(row.payment().provider(), row.payment().status(),
                        row.payment().capturedAt());
        TradingViews.RatingView rating = row.rating() == null ? null
                : new TradingViews.RatingView(row.rating().stars(), row.rating().createdAt());
        return new TradingViews.OrderView(row.id(), row.status(), row.origin(), row.listingId(),
                row.listingTitle(), new TradingViews.PartyView(row.buyerId(), row.buyerName()),
                new TradingViews.PartyView(row.sellerId(), row.sellerName()), row.itemPrice(), row.fee(),
                row.total(), row.paymentDueAt(), row.paidAt(), row.completedAt(), row.createdAt(), contact,
                payment, canRate, rating);
    }

    private TradingViews.OrderSummary summary(OrderRow row, boolean seller) {
        TradingViews.PartyView counterparty = seller
                ? new TradingViews.PartyView(row.buyerId(), row.buyerName())
                : new TradingViews.PartyView(row.sellerId(), row.sellerName());
        return new TradingViews.OrderSummary(row.id(), row.status(), row.origin(), row.listingId(),
                row.listingTitle(), row.itemPrice(), row.fee(), row.total(), row.paymentDueAt(),
                row.createdAt(), counterparty);
    }

    private static Result<TradingPage<TradingViews.OrderSummary>> invalidFilter(String message) {
        return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, message);
    }

    private static <T> Result<T> notFound(String message) {
        return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, message);
    }
}
