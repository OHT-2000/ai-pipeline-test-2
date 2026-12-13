# FEAT-008 — Orders and simulated payment

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-003 answered 2026-12-11: deterministic capture, double-entry ledger,
  fee 0, no refunds, no wallets; Q-016 answered 2026-12-13: one 1–5 star rating per completed order)
- Business owner / source references: SRC-1 "Initial implementation mimics the monetary transactions (i.e.
  no payment API integration)", "product price"; SRC-2 order lifecycle; Q-024, Q-025, Q-031
- Depends on (FEAT IDs): FEAT-005, FEAT-006, FEAT-002
- Requirement / RULE / NFR IDs: FR-801…FR-813, RULE-801…RULE-811, NFR-012, ADR-007, DB-014…DB-016, DB-028

## 1. Business objective and boundaries (BA)
A winning bid or a buy-now action must become a concrete, auditable purchase with a price, a buyer, a
seller, a payment window and a completion state — using simulated money only, as the source requires.

Actors: buyer (pays, cancels before payment, confirms receipt), seller (fulfilment, reads orders), system
(expiry, auto-completion, ledger).
In scope: order creation from buy-now and auction win, payment window, simulated capture, internal ledger,
cancellation before payment, completion, order lists and detail, contact-detail exposure after payment,
rating submission and rating aggregate display. Auction-win integration is invoked by FEAT-007 through the
`CreateOrder` service; FEAT-008 owns the service and its tests.
Exclusions: real payment provider, refunds, payouts, invoices, shipping, tax, dispute resolution,
chargebacks, partial payments, wallets.

## 2. Functional requirements and workflows (BA)
- **FR-801** A buy-now on a fixed-price listing creates an order with origin `BUY_NOW` and the listing price.
- **FR-802** An auction win creates an order with origin `AUCTION_WIN` and the winning amount. A listing
  has at most one active order; cancelled and expired orders remain history and do not block resale.
- **FR-803** An order starts `AWAITING_PAYMENT` with `paymentDueAt = createdAt + 48 h`.
- **FR-804** The buyer pays through a simulated capture that always succeeds and writes ledger entries.
- **FR-805** The buyer may cancel before payment; the listing returns to `ACTIVE` (fixed price) or
  `EXPIRED` (auction).
- **FR-806** Unpaid orders expire after the payment window; the order becomes `EXPIRED`, an auction listing
  becomes `EXPIRED`, and a fixed-price listing returns to `ACTIVE` and may be sold again.
- **FR-807** The buyer confirms receipt, or the order auto-completes 14 days after payment.
- **FR-808** Buyers and sellers list and read their own orders; unrelated users receive `404`.
- **FR-809** Counterparty email and phone are returned only when the order is `PAID` or `COMPLETED`.
- **FR-810** Payment and order creation require `Idempotency-Key`; replays return the original response.
- **FR-811** The buyer of a `COMPLETED` order may submit exactly one 1–5 star rating for the listing; a
  second rating is rejected.
- **FR-812** Rating submission returns the updated listing average and count; listing cards and detail expose
  the rating average and count, or a "no ratings" state when the listing has no ratings.
- **FR-813** A buy-now while the listing already has an `AWAITING_PAYMENT` or `PAID` order returns `409
  MARKETPLACE_ALREADY_SOLD`; the database enforces at most one active order per listing.

Flows: buy-now → order → pay → PAID → confirm → COMPLETED → optional rating. Auction close → order → same
flow.
Failure: already sold → `409`; self-purchase → `403`; payment after window → `409`; unrelated order read →
`404`.

## 3. Business rules and edge cases (BA)
RULE-801 (origin), RULE-802 (one order per listing), RULE-803 (payment window), RULE-804 (simulated
payment and ledger), RULE-805 (no self-purchase), RULE-806 (price composition, fee 0), RULE-807
(completion), RULE-808 (cancellation), RULE-809 (ledger immutability), RULE-810 (one rating per completed
order).

Edge cases: paying an already paid order returns the original success (idempotent) rather than an error;
paying after expiry returns `409 MARKETPLACE_PAYMENT_WINDOW_CLOSED`; cancelling a paid order is not
supported (`409 MARKETPLACE_INVALID_STATE_TRANSITION`) and is recorded as a policy gap in Q-003; a seller
suspended after payment still has the order visible to the buyer and admin; ledger entries are unique per
(order, account, direction) so a retry cannot duplicate them; auto-completion running twice sets
`completedAt` once.

## 4. Acceptance criteria (BA)
- **AC-090** Buy-now on an active fixed-price listing creates one `AWAITING_PAYMENT` order with
  `origin=BUY_NOW`, `itemPrice` equal to the listing price, `fee` 0, `total` equal to `itemPrice`, and
  `paymentDueAt` 48 h after creation; the listing becomes `SOLD`.
- **AC-091** Paying an `AWAITING_PAYMENT` order returns `PAID`, writes one `CAPTURED` payment with
  `provider=SIMULATED`, and writes ledger entries whose amounts sum to zero for that order.
- **AC-092** Replaying the payment request with the same `Idempotency-Key` returns the original response and
  creates no second payment row or ledger entries.
- **AC-093** The seller attempting buy-now or payment on their own listing receives `403
  MARKETPLACE_SELF_PURCHASE`.
- **AC-094** Paying after `paymentDueAt` returns `409 MARKETPLACE_PAYMENT_WINDOW_CLOSED` and leaves the order
  unpaid.
- **AC-095** An unpaid order past its window is transitioned to `EXPIRED` by the job exactly once; a
  fixed-price listing returns to `ACTIVE` and an auction listing becomes `EXPIRED`. The expired order remains
  historical and does not count as active.
- **AC-096** A buyer cancelling before payment returns `CANCELLED`, and the listing returns to `ACTIVE`
  (fixed price) or `EXPIRED` (auction); cancelling a paid order returns `409`. The cancelled order remains
  historical.
- **AC-184** Creating an order without `Idempotency-Key` returns `400
  MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED`; replaying the same key and body returns the original order and
  creates no second row (FR-810).
- **AC-185** After a fixed-price order expires, a second buy-now creates a new `AWAITING_PAYMENT` order; the
  expired order stays `EXPIRED` history and the partial unique index allows exactly one active order.
- **AC-186** After a fixed-price order is cancelled, a second buy-now creates a new `AWAITING_PAYMENT` order;
  the cancelled order stays `CANCELLED` history.
- **AC-187** A buy-now while the listing already has an `AWAITING_PAYMENT` or `PAID` order returns `409
  MARKETPLACE_ALREADY_SOLD` and creates no order (FR-813).
- **AC-218** A direct SQL `UPDATE` or `DELETE` on `ledger_entry` fails at the database, and a retried payment
  cannot create a duplicate ledger row or change the zero-sum balance for the order (FR-804, RULE-809).
- **AC-097** Confirming receipt returns `COMPLETED` with `completedAt`; a second confirmation is idempotent;
  auto-completion 14 days after payment produces the same state.
- **AC-098** A buyer sees only their purchases and a seller only their sales; an unrelated user receives
  `404`; `counterpartyContact` is `null` before payment and populated after payment.
- **AC-150** The buyer of a `COMPLETED` order submitting `stars` 1–5 receives `201` with the rating; the
  listing average and count reflect it, and the order detail returns the rating and `canRate=false`.
- **AC-151** A second rating for the same order returns `409 MARKETPLACE_DUPLICATE_RATING`; rating an order
  that is not `COMPLETED` returns `409 MARKETPLACE_RATING_NOT_ALLOWED`; a non-buyer receives `403`; a star
  value outside 1–5 returns `400`.
- **AC-152** Listing cards and detail return the rating average and count (or `null` when unrated), and the
  UI shows stars plus a text equivalent; a listing with no ratings shows "No ratings yet" rather than zero
  stars.
- **AC-153** The order detail shows the rating form only for the buyer of a `COMPLETED` unrated order, with
  keyboard-operable stars and a clear success/duplicate message at 1280x800 and 360x800; axe reports no
  serious or critical violations.

- **AC-088** The orders list and order detail render at 1280x800 and 360x800 with status badges, item price/fee/total breakdown, a clear "Simulated payment" label, payment due time, and the payment, confirm or cancel action appropriate to the state; counterparty contact appears only after PAID; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-099** When payment returns 409 MARKETPLACE_PAYMENT_WINDOW_CLOSED, 403 MARKETPLACE_SELF_PURCHASE or a 5xx, the order page shows the mapped safe message, keeps the order state, prevents double payment and offers reload or retry only when safe; a successful payment shows PAID and announces it politely.

## 5. Architecture and interface contracts (Architect)
Components: `trading.api` (`OrderController`, `RatingController`), `trading.application` (`CreateOrder`,
`PayOrder`, `CancelOrder`, `ConfirmReceipt`, `RateOrder`, `ExpireOrders`, `AutoCompleteOrders`),
`trading.domain` (`Order`, `Payment`, `Ledger`, `Rating`, `PaymentGateway` port), `trading.infrastructure`
(`SimulatedGateway`, repositories, scheduler). Contracts: `contracts/api-v1.md` §9. Trust boundary: only
the buyer pays and rates; only participants read. Failure behaviour: any failure rolls back order, payment,
ledger and rating together. ADR-007.

## 6. Persistence and migration (Database Expert)
`V006__orders_payments_ratings.sql`: `marketplace_order` (DB-014, party and total checks, partial unique
index on active statuses `AWAITING_PAYMENT`, `PAID`, `COMPLETED`; a cancelled or expired order releases the
listing for resale), `payment` (DB-015, partial unique `CAPTURED` per order), `ledger_entry` (DB-016,
unique per account and direction, append-only triggers), `order_rating` (DB-028, unique order, stars check,
immutable rows). Indexes for buyer/seller lists, expiry and completion jobs. Transaction: capture writes
payment, order state, listing state and ledger atomically; rating writes one row and never mutates the
order.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/trading/**`,
`backend/src/main/resources/db/migration/V006__orders_payments_ratings.sql`,
`frontend/src/features/orders/{OrdersPage.tsx,OrderDetailPage.tsx,PaymentPanel.tsx,RatingForm.tsx}`.
Steps: order aggregate with transitions returning `Result`; payment port and simulated gateway; ledger
writer with balance assertion; idempotency integration; expiry and auto-complete jobs; rating command with
unique-order guard and star validation; contact-detail projection gated by status; controllers; frontend
order list, detail with simulated-payment labelling and rating form; tests tagged `feature-008`.
Discretion: provider reference format, ledger description field, UI payment confirmation copy, star icon
shape.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-801 | AC-090 | buy-now fixed price | order fields, listing SOLD |
| TEST-802 | AC-091 | pay order | PAID, ledger sums to zero |
| TEST-803 | AC-092 | replay payment key | same response, one payment |
| TEST-804 | AC-093 | seller buys own listing | 403 |
| TEST-805 | AC-094 | pay after due date | 409 |
| TEST-806 | AC-095 | expire job twice | EXPIRED once, listing state |
| TEST-807 | AC-096 | cancel before/after payment | CANCELLED / 409 |
| TEST-808 | AC-097 | confirm twice; auto-complete | COMPLETED idempotent |
| TEST-809 | AC-098 | order visibility and contact gating | scoped reads, contact null before PAID |
| TEST-810 | AC-150 | rate a completed order | 201, listing average/count updated |
| TEST-811 | AC-151 | duplicate, premature, non-buyer, star 0/6 | 409/403/400, no row |
| TEST-812 | AC-153 | rating UI states | form only for eligible buyer, keyboard, axe clean |
| TEST-813 | AC-088 | orders list/detail at 1280x800 and 360x800 | status, breakdown, simulated label, actions, axe clean |
| TEST-814 | AC-099 | payment/self-purchase/5xx failures | mapped message, state preserved, no double payment |
| TEST-815 | AC-152 | unrated and rated listing | `rating=null` then average/count; UI text equivalent |
| TEST-816 | AC-184 | create order without key; replay same key | 400 / original order; one row |
| TEST-817 | AC-185 | expire unpaid fixed-price order, then buy again | new order; old EXPIRED; one active |
| TEST-818 | AC-186 | cancel order, then buy again | new order; old CANCELLED |
| TEST-819 | AC-187 | buy while an active order exists | 409 MARKETPLACE_ALREADY_SOLD; no new order |
| TEST-820 | AC-218 | direct ledger update/delete; retry payment | DB rejects mutation; no duplicate row; zero-sum preserved |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-008`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/orders`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-088, AC-090…AC-099, AC-150/AC-151/AC-152/AC-153, AC-184…AC-187 and AC-218 verified; checks pass;
ledger balance and immutability tests pass; rating uniqueness and immutability tests pass; one-active-order
and resale tests pass; no blocker/major findings; UI labels money as simulated; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-003 answered 2026-12-11**: deterministic internal capture that always succeeds, double-entry ledger,
fee 0, no refunds, no wallets. Consequences: AC-091/AC-092/AC-094/AC-096 stand as written; a paid order
cannot be cancelled by either party in baseline-4 (no refunds), which is the accepted POC behaviour; the
`payment` table keeps only `CAPTURED`/`FAILED` states. **Q-016 answered 2026-12-13**: one 1–5 star
product rating per completed order, buyer only, no free text. Assumptions A-05…A-08 confirmed. Review:
same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-088, AC-099, AC-152, AC-153.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/orders`, `/orders/:id`; payment panel; rating form.
- **Layout and copy:** buyer/seller tabs; order card with listing title, status, total and due time; detail with "Item price", "Fee", "Total", "Simulated payment - no money moves", "Payment due", "Pay now", "Cancel order", "Confirm receipt"; counterparty contact under "Contact details" only after PAID; after completion, "Rate this purchase" with five labelled stars and "Submit rating".
- **Components and tokens:** `Tabs`, `DataTable`/cards, `StatusBadge`, `PriceDisplay`, `Alert`, `Button`, `ConfirmDialog`, `Dialog`, `EmptyState`, `RatingForm`, `RatingStars`, `rating` token.
- **Forms and validation:** payment requires an idempotency key and a confirmation dialog; no double submit; cancel is confirmed; confirm receipt is idempotent; contact details are not rendered before PAID; rating requires one star and submits once.
- **State matrix:** loading; empty orders; AWAITING_PAYMENT; PAID; COMPLETED; CANCELLED; EXPIRED; payment window closed; self-purchase; rating idle/submitting/success/duplicate/not-allowed; 403/404; 429; 5xx; success.
- **Accessibility and responsive:** status text plus badge, money with tabular numerals, focus to alert on failure, dialog focus trap, cards at 360 px, rating stars keyboard operable, axe clean.
- **Browser scenarios and evidence:** buy-now order; pay; confirm receipt; rate a completed order; duplicate rating; payment after window; cancel before payment; seller view. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-088, AC-099, AC-152, AC-153.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-088, AC-099, AC-152 and AC-153.
- Any candidate change invalidates all previous reviews.
