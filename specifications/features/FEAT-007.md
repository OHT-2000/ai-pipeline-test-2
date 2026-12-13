# FEAT-007 — Auction bidding engine and automatic close

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-001 and Q-002 answered 2026-12-11; Q-012 and Q-019 answered
  2026-12-13: manual bidding only, SSE with polling fallback)
- Business owner / source references: SRC-1 "bidding system for products", "buyer can be anonymous or
  logged in"; SRC-2 auction lifecycle; Q-024, Q-025
- Depends on (FEAT IDs): FEAT-005, FEAT-006, FEAT-002, FEAT-008
- Requirement / RULE / NFR IDs: FR-701…FR-714, RULE-605, RULE-701…RULE-710, RULE-713, NFR-002, NFR-012,
  NFR-016, ADR-006, DB-012, DB-013

## 1. Business objective and boundaries (BA)
Auctions create urgency and a fair, transparent price discovery mechanism. A bidder must see the current
price and place a valid bid; the platform must close the auction exactly once at the announced time and hand
the winner to the order flow.

Actors: bidder (authenticated user), seller (cannot bid), system scheduler (closes auctions).
In scope: bid placement and validation, public bid history (via FEAT-006), buy-now on auctions, automatic
close with reserve handling, winner and loser marking, order hand-off, idempotent retries, concurrency.
Exclusions: bid retraction, proxy/automatic bidding (Q-012), anti-sniping extension, second-chance offers,
reserve-price visibility, shill-bid detection, notifications (EXC-04).

## 2. Functional requirements and workflows (BA)
- **FR-701** A bidder submits an amount; the platform validates eligibility, auction state and amount.
- **FR-702** The accepted bid becomes the high bid, the previous high bid becomes `OUTBID`, and the auction
  counters update atomically.
- **FR-703** A rejected bid returns the reason and the current minimum acceptable amount.
- **FR-704** A bidder may buy now when the seller offered a buy-now price and the auction is open.
- **FR-705** At `endsAt` the scheduler closes every due auction exactly once.
- **FR-706** A close with a high bid at or above the reserve creates an order for the winner and marks the
  bid `WON`; other bids become `LOST`.
- **FR-707** A close below reserve or without bids marks the auction unsold and the listing `EXPIRED`.
- **FR-708** A suspended, archived or cancelled listing closes without a winner.
- **FR-709** Bid and buy-now endpoints require an `Idempotency-Key`; replays return the original response.
- **FR-710** Bidding is rate limited per RULE-106.
- **FR-711** The scheduler records each run in `scheduled_job_run` with claimed and failed counts.
- **FR-712** Bid attempts on a hidden listing return `404 MARKETPLACE_NOT_FOUND`.
- **FR-713** The listing detail receives bid and close updates over a server-sent events stream
  (`GET /api/v1/catalog/listings/{id}/events`); the stream is public, sends the current state on connect,
  emits `bid` and `closed` events, and never includes bidder identity.
- **FR-714** The listing detail auction panel shows current high bid (or start price), bid count, `endsAt`,
  server-computed remaining time and reserve-met state without exposing the reserve amount.

Flows: open auction → bid (validate → lock → insert → outbid previous) → repeat → close job → order.
Failure flows: too low → `409` with minimum; self-bid → `403`; closed → `409`; lost race → `409` with new
high; missing key → `400`.

## 3. Business rules and edge cases (BA)
RULE-605 (auction display), RULE-701 (minimum bid), RULE-702 (self-bidding), RULE-703 (eligibility),
RULE-704 (open window),
RULE-705 (finality), RULE-706 (winner), RULE-707 (buy-now), RULE-708 (unsold), RULE-709 (concurrency),
RULE-710 (idempotent close). Edge cases: a bid exactly at the minimum is accepted; two identical amounts
cannot coexist (unique constraint) so the loser gets `BID_OUTBID`; a bid arriving in the same second as
`endsAt` is rejected when the server clock is at or past `endsAt`; the close job running twice produces one
order; an auction whose listing was suspended mid-flight closes `CLOSED_UNSOLD`; restart after downtime
closes all overdue auctions in one run.

## 4. Acceptance criteria (BA)
- **AC-070** A first valid bid at exactly the start price returns `201`, is `ACTIVE`, and the auction reports
  `bidCount = 1` and that amount as the current high bid.
- **AC-071** A bid below current high plus minimum increment returns `409 MARKETPLACE_BID_TOO_LOW` with
  `meta.minimumAcceptableAmountMinor` equal to the minimum accepted amount, and no bid row is created.
- **AC-072** The seller bidding on their own auction returns `403 MARKETPLACE_SELF_BIDDING`.
- **AC-073** A bid at or after `endsAt` returns `409 MARKETPLACE_AUCTION_CLOSED`, even if the close job has
  not yet run.
- **AC-074** An anonymous bid request returns `401 MARKETPLACE_UNAUTHENTICATED`.
- **AC-075** Two concurrent bids for the same amount result in exactly one accepted bid, one
  `409 MARKETPLACE_BID_OUTBID`, exactly one `ACTIVE` bid and a `bidCount` equal to the number of accepted
  bids.
- **AC-076** Closing an auction whose high bid meets the reserve sets the auction `CLOSED_SOLD`, marks the
  winning bid `WON`, sets the listing `SOLD`, creates exactly one order with `origin=AUCTION_WIN` for the
  winning amount, and a second job run creates no additional order.
- **AC-077** Closing an auction whose high bid is below the reserve sets `CLOSED_UNSOLD`, sets the listing
  `EXPIRED`, creates no order, and marks remaining bids `LOST`.
- **AC-078** Buy-now on an auction with a buy-now price creates an order with `origin=BUY_NOW` at that
  price, closes the auction `CLOSED_SOLD`, and marks all existing bids `OUTBID`.
- **AC-079** Buy-now without a configured price returns `409 MARKETPLACE_BUY_NOW_UNAVAILABLE`.
- **AC-080** A bid without `Idempotency-Key` returns `400 MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED`; replaying the
  same key and body returns the original response and creates no second bid.
- **AC-065** Auction detail exposes the reserve-met flag but never the reserve amount, and
  `timeRemainingSeconds` is 0 after the end time.

- **AC-081** The listing detail auction panel renders at 1280x800 and 360x800 with current high bid, bid count, minimum next bid, static end time and countdown, bid history with masked bidders, and a sticky bid/buy-now action; anonymous, seller, closed and ended states disable the action with an explanation; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-082** A 409 MARKETPLACE_BID_TOO_LOW or MARKETPLACE_BID_OUTBID response shows the new minimum or current high from `meta`, preserves the entered amount for editing, focuses the amount field and announces the error; a successful bid updates the panel and announces acceptance; a 401 prompts sign-in with `returnTo`; a 429 shows the retry delay and disables the action.
- **AC-083** The listing detail event stream sends the current auction state on connect and a `bid` event
  within 2 seconds of an accepted bid from another session, updating the high bid and count without a page
  reload; a `closed` event disables the bid action and shows the final state; reconnecting resumes without
  duplicate announcements and no bidder identity is present.
- **AC-180** A bidder exceeding the bid rate limit receives `429 MARKETPLACE_RATE_LIMITED` with
  `Retry-After`; no bid row is created (FR-710).
- **AC-181** Each close-job run writes one `scheduled_job_run` row with `claimed_count` and `failed_count`;
  a second run over the same due auctions claims none and creates no order (FR-711).
- **AC-182** A bid or buy-now attempt on a `DRAFT`, `SUSPENDED` or `ARCHIVED` listing returns `404
  MARKETPLACE_NOT_FOUND` (FR-712).
- **AC-183** A suspended bidder receives `403 MARKETPLACE_ACCOUNT_SUSPENDED` and no bid row is created
  (RULE-703).
- **AC-216** After the first accepted bid, changing the auction start price, reserve, buy-now price,
  minimum increment or window returns `409 MARKETPLACE_AUCTION_TERMS_LOCKED` and leaves the terms
  unchanged; editing title, description, category or images still succeeds and creates one revision row
  (FR-510, RULE-507).
- **AC-217** When an auction's listing is suspended or archived before `endsAt`, the close job sets the
  auction `CLOSED_UNSOLD`, creates no order and no fee, marks remaining bids `LOST`, and records one
  `scheduled_job_run` (FR-708, RULE-710).

## 5. Architecture and interface contracts (Architect)
Components: `trading.api` (`BidController`, `BuyNowController`, `ListingEventController`),
`trading.application` (`PlaceBid`, `BuyNow`, `CloseDueAuctions`, `PublishListingEvent`),
`trading.domain` (`Auction`, `Bid`, `BidPolicy`), `trading.infrastructure`
(repositories with pessimistic locking, scheduler, SSE emitter registry). Contracts:
`contracts/api-v1.md` §8. Trust boundary: bids are authenticated; price is server-validated; the event
stream is public and identity-free. Failure behaviour: job failure is logged and retried next tick; no
partial order; a dropped stream is reconnected by the client. ADR-006 (close scheduler), ADR-002 (unique
amount index).

## 6. Persistence and migration (Database Expert)
`V007__auction.sql`: `auction` (DB-012) with window/reserve/buy-now checks including
`buy_now_price_minor >= reserve_price_minor` when a reserve is set, `bid` (DB-013) with
`UNIQUE (listing_id, amount_minor)`, partial unique index for one `ACTIVE` bid, immutability triggers for
amount/identity, FK `auction.current_high_bid_id`. Lock order: auction row first, then bid rows, then
listing. Close and order creation share one transaction. No backfill.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/trading/{api,application,domain,infrastructure}`,
`backend/src/main/resources/db/migration/V007__auction.sql`,
`frontend/src/features/bidding/{BidPanel.tsx,BidHistory.tsx,BuyNowButton.tsx,useListingEvents.ts}`.
Steps: auction aggregate with `Result`-returning `placeBid`; repository `findForUpdate`; bid insertion and
outbid update; counters; buy-now path; close job with `SKIP LOCKED` and guarded update; call the
`CreateOrder` application service owned by FEAT-008; idempotency filter integration; in-process SSE
registry with heartbeat and state-on-connect; frontend `EventSource` hook with reconnect and no duplicate announcements; tests tagged
`feature-007`.
Discretion: scheduler batch size, logging detail, SSE heartbeat interval.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-701 | AC-070 | bid at start price | 201, counters |
| TEST-702 | AC-071 | bid one cent below minimum | 409 + meta |
| TEST-703 | AC-072 | seller bid | 403 |
| TEST-704 | AC-073 | bid after end | 409 |
| TEST-705 | AC-074 | anonymous bid | 401 |
| TEST-706 | AC-075 | concurrent equal bids | 1 accepted, 1 conflict |
| TEST-707 | AC-076 | close above reserve twice | one order, WON |
| TEST-708 | AC-077 | close below reserve | unsold, EXPIRED |
| TEST-709 | AC-078 | buy-now | order, bids OUTBID |
| TEST-710 | AC-079 | buy-now without price | 409 |
| TEST-711 | AC-080 | missing key / replay | 400 / same response |
| TEST-712 | AC-083 | SSE connect, external bid, close, reconnect | state, bid, closed, no duplicates |
| TEST-713 | AC-081 | auction panel at 1280x800 and 360x800 | current/minimum/count/end/actions/axe clean |
| TEST-714 | AC-082 | too-low/outbid/401/429 states | meta amount, preserved input, focus, retry delay |
| TEST-715 | AC-065 | auction detail reserve/time | reserveMet flag, no amount, 0 remaining |
| TEST-716 | AC-180 | exceed bid rate limit | 429 with Retry-After; no bid row |
| TEST-717 | AC-181 | run close job twice | one job-run row per run; second claims none, no extra order |
| TEST-718 | AC-182 | bid/buy-now on DRAFT/SUSPENDED/ARCHIVED listing | 404 MARKETPLACE_NOT_FOUND |
| TEST-719 | AC-183 | suspended bidder bids | 403 MARKETPLACE_ACCOUNT_SUSPENDED; no bid row |
| TEST-720 | AC-216 | edit auction terms after first bid; edit title/images | 409 terms unchanged; revision created |
| TEST-721 | AC-217 | suspend/archive listing before close; run job | CLOSED_UNSOLD, no order/fee, bids LOST, job row |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-007`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/bidding`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker (PostgreSQL for lock tests), Node 20+.

## 9. Definition of done
AC-070…AC-083, AC-065, AC-180…AC-183, AC-216 and AC-217 verified including a real-PostgreSQL concurrency
test; SSE integration test passes; checks pass; no blocker/major findings; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-001 answered 2026-12-11**: the seller chooses the selling mode per listing; reserve, buy-now,
increment, duration and bid finality are approved defaults A-09 confirmed by baseline-4.
**Q-002 answered 2026-12-11**: bidders must be authenticated, so AC-074 stands and anonymous visitors only
see the listing. **Q-012 answered 2026-12-13**: manual bidding only; proxy/automatic, sealed-bid and
anti-sniping are excluded. **Q-019 answered 2026-12-13**: anonymous SSE with `bid`/`closed` events and a
15 s polling fallback; REST remains authoritative. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-065, AC-081, AC-082, AC-083.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/listings/:id` auction detail; bid panel and bid history.
- **Layout and copy:** desktop sticky right column; mobile sticky bottom bar above the safe area. Copy: "Current bid", "Minimum next bid", "Bids", "Ends", "Reserve not met", "Buy now for {amount}", "Sign in to bid", "You cannot bid on your own listing", "This auction has ended."; live updates announce "New bid {amount}" only once.
- **Components and tokens:** `BidPanel`, `BidHistory`, `PriceDisplay`, `Countdown`, `MoneyInput`, `Button`, `Alert`, `Badge`, `Dialog` for buy-now confirmation, `useListingEvents`.
- **Forms and validation:** amount is a money input with EUR suffix; submit disabled when anonymous/seller/closed; idempotency key generated per attempt; no silent retry.
- **State matrix:** no bids; bids present; reserve not met; ending soon; ended/closed sold/unsold; anonymous; seller; authenticated eligible; live update; reconnecting; 401; 403 self-bid; 409 too low/outbid/closed; 429; 5xx; buy-now unavailable; success.
- **Accessibility and responsive:** amount field labelled, error association, focus to amount after rejection, polite announcements, countdown not per-second announced, 44 px targets, sticky bar not covering content, axe clean.
- **Browser scenarios and evidence:** anonymous detail; bid too low; successful bid; outbid race; second session bid updates the first; auction close; seller view; ended auction. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-081, AC-082, AC-083.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-065, AC-081, AC-082 and AC-083.
- Any candidate change invalidates all previous reviews.
