# Business rules catalogue

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval** (revision r5: 101 rules; Q-024…Q-033 remediation decisions recorded in `decisions/remediation-decisions-2026-12-13.md`)
- Owner of business rules: Product Owner. Author: BA role pass. Sources: `SRC-1`, `SRC-2` (SRC-2 takes precedence), and Product Owner decisions Q-001…Q-033.
- Format: ID · trigger · conditions · outcome · exceptions · example · source · approval.
- All rules are resolved; no rule is marked as depending on an unresolved question.

## Platform-wide rules

### RULE-101 — Uniform error representation
- Trigger: any API request that does not succeed.
- Conditions: response status ≥ 400.
- Outcome: body is RFC 7807 `application/problem+json` containing `type`, `title`, `status`, `detail`,
  `instance`, `code` (stable machine code from `contracts/error-codes.md`) and, for validation failures,
  `errors[]` with `field` and `message`. Stack traces, SQL and exception class names are never returned.
- Exceptions: none.
- Example: `POST /api/v1/auth/login` with wrong password → `401`, `code=MARKETPLACE_INVALID_CREDENTIALS`.
- Source: NFR-006; SRC-1 "Result pattern for predictable errors".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-102 — Monetary representation
- Trigger: any amount accepted, stored or returned.
- Conditions: always.
- Outcome: amounts are integer **minor units** (cents) in JSON (`amountMinor`) plus ISO-4217 `currency`
  fixed to `EUR`. Decimal input with more than 2 fraction digits is rejected. Negative amounts are
  rejected for listing prices and bids.
- Exceptions: ledger and refund entries may be modelled as signed amounts internally, but exposed
  amounts are non-negative with an explicit `direction`.
- Example: `19.99 EUR` ↔ `{"amountMinor": 1999, "currency": "EUR"}`.
- Source: SRC-1 "product price"; NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-103 — Time representation
- Trigger: any timestamp in API, storage or logs.
- Outcome: UTC, ISO-8601 with `Z` (`2026-12-11T09:00:00Z`); database columns are `timestamptz`.
  Business rules evaluate time against the server UTC clock; no client-supplied "now" is trusted.
- Source: NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-104 — Predictable failures do not throw
- Trigger: a use case rejects input or violates a business rule.
- Outcome: the domain/application layer returns `Result.Err(DomainError)`; controllers map it to the
  declared HTTP status and error code. Exceptions are used only for infrastructure faults and
  programming errors, which map to `500 MARKETPLACE_INTERNAL_ERROR`.
- Source: SRC-1 "Result pattern for predictable errors, exceptions for exceptional error"; NFR-006.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-105 — Idempotent money and bid mutations
- Trigger: `POST` bid, `POST` order, `POST` payment.
- Conditions: client supplies `Idempotency-Key` (UUID, ≤ 64 chars).
- Outcome: first request executes and stores the response; replays with the same key and same request
  body return the stored response with the original status; same key with a different body returns
  `409 MARKETPLACE_IDEMPOTENCY_CONFLICT`. Missing key on these endpoints → `400`.
- Source: NFR-012, NFR-013.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-106 — Rate limits
- Trigger: authentication, password reset, bidding, messaging, reporting, uploads.
- Outcome: fixed-window limits per user (or per IP for anonymous): login 10/15 min/IP + 5/15 min/account,
  registration 5/h/IP, password reset 3/h/account, bids 30/min/user, messages 20/h/thread,
  comments 20/h/user, reports 10/day/user, uploads 30/h/user. Excess →
  `429 MARKETPLACE_RATE_LIMITED` with `Retry-After`.
- Source: NFR-013.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Identity and session rules (FEAT-003)

### RULE-301 — Email identity
- Trigger: registration, login, password reset.
- Outcome: email is trimmed, lower-cased and stored in a `citext` unique column; uniqueness is
  case-insensitive. Format must be a single `@`, valid domain part, ≤ 254 chars.
- Exceptions: a previously erased account's email remains reserved as a non-personal placeholder so the
  same address cannot silently inherit the old account's history.
- Source: SRC-1 "login … authentication".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-302 — Password policy
- Trigger: registration, password change, password reset.
- Outcome: 12–128 characters; must contain at least three of {lower-case, upper-case, digit, symbol};
  must not equal the email local part; must not appear in the bundled 10 000-entry common-password list.
  Rejection → `400 MARKETPLACE_WEAK_PASSWORD` with field error.
- Source: SRC-1 "personal data security"; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-303 — Credential storage
- Trigger: any password write.
- Outcome: Argon2id hash (memory 64 MiB, iterations 3, parallelism 4, 16-byte salt) in
  `app_user.password_hash`; plaintext is never logged, stored or returned. Password change revokes all
  refresh tokens.
- Source: NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-304 — Account lockout
- Trigger: failed login.
- Outcome: 5 consecutive failures for an account within 15 min lock authentication for 15 min
  (`423 MARKETPLACE_ACCOUNT_LOCKED`); a successful login resets the counter. Lockout state is stored,
  not in memory.
- Source: NFR-013.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-305 — Session tokens
- Trigger: login, refresh.
- Outcome: access token JWT HS256, 15 min TTL, claims `sub`, `jti`, `iat`, `exp`, `roles`, `ver`;
  refresh token is a 32-byte random opaque value, stored only as SHA-256 hash, 14-day TTL, rotated on
  every use. Reuse of a rotated token revokes the whole token family and returns `401`.
- Source: SRC-1 "login, logout"; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-306 — Logout
- Trigger: `POST /api/v1/auth/logout`.
- Outcome: presented refresh token (and its family) revoked, cookie cleared; the endpoint returns `204`
  even when no valid token is presented. Access tokens remain valid until expiry (≤ 15 min).
- Source: SRC-1 "logout".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-307 — No account enumeration
- Trigger: registration with existing email, password reset for unknown email.
- Outcome: password reset always returns `202` with an identical body and comparable timing; registration
  returns `409 MARKETPLACE_EMAIL_TAKEN` as an accepted POC trade-off. Email verification is deferred;
  registration validates email syntax only (Q-028).
- Source: NFR-001; Q-028.
- Approval: confirmed by Product Owner (Q-028, 2026-12-13).

### RULE-308 — Consent
- Trigger: registration.
- Outcome: terms and privacy consent are mandatory and recorded in `consent_record` with document
  version and timestamp; marketing consent is optional and separately recorded. Without mandatory
  consent, registration returns `400 MARKETPLACE_CONSENT_REQUIRED`.
- Source: SRC-1 "EU GDPR"; NFR-001.
- Approval: confirmed by Product Owner (Q-010 boolean acceptance; Q-005 retention), 2026-12-13.

### RULE-309 — Account state gates authentication
- Trigger: login, refresh, any authenticated request.
- Outcome: `SUSPENDED` accounts cannot use the API (`403 MARKETPLACE_ACCOUNT_SUSPENDED`).
  `PENDING_DELETION` accounts may authenticate only to cancel erasure: a restricted token permits only
  `POST /api/v1/me/privacy/erasure/cancel` and `POST /api/v1/auth/logout`; every other endpoint returns
  `403 MARKETPLACE_ACCOUNT_PENDING_DELETION`. `DELETED` accounts are indistinguishable from unknown
  credentials (`401`). Suspension and erasure requests revoke all refresh tokens immediately.
- Source: NFR-001; moderation; Q-026.
- Approval: confirmed by Product Owner (Q-026, 2026-12-13).

## Authorization rules (FEAT-004)

### RULE-401 — Role model
- Trigger: any authenticated request.
- Outcome: a user always holds `USER`; `SELLER` is granted at registration (the source requires a seller to
  be registered); `MODERATOR` and `ADMIN` are additive and may coexist. `SELLER` is the capability required
  to create or publish listings. Roles are resolved from the database per request (60 s cache) so grants
  take effect without re-login.
- Source: SRC-2 "RBAC with admin, moderator, seller roles" and "To be a seller user has to be registered";
  SRC-1 "RBAC with roles - Admin, moderator, user".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-402 — Role administration
- Trigger: grant/revoke role request.
- Outcome: only `ADMIN` may grant or revoke `MODERATOR`/`ADMIN`; `USER` cannot be removed; `SELLER` is
  granted at registration and is not administratively revoked in baseline 1. Self-grant of `MODERATOR` or
  `ADMIN` is forbidden (`403 MARKETPLACE_SELF_ROLE_CHANGE`); a user may not revoke their own `ADMIN` role
  while they are the last active admin (`409 MARKETPLACE_LAST_ADMIN`).
- Source: SRC-1 "RBAC"; SRC-2 seller role.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-403 — Effective authorization
- Trigger: every protected operation.
- Outcome: two checks are mandatory — capability (role) and resource ownership/relationship
  (seller owns listing, buyer owns order, participant in thread). Missing capability →
  `403 MARKETPLACE_FORBIDDEN`; existing resource with wrong owner → `403 MARKETPLACE_NOT_OWNER`;
  absent resource → `404 MARKETPLACE_NOT_FOUND` (no existence leak across owners).
- Source: NFR-001; SRC-1 "authorization".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-404 — Suspension effect
- Trigger: user suspended by moderator/admin.
- Outcome: all refresh tokens revoked; authenticated requests rejected with
  `403 MARKETPLACE_ACCOUNT_SUSPENDED`; active listings become `SUSPENDED` and hidden from the catalog;
  open auctions are cancelled without a winner (RULE-710); paid orders remain for the counterparty and
  admins but the suspended user has no access.
- Source: moderation; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-405 — Audit of privileged actions
- Trigger: role change, moderation action, banner change, category change, privacy request handling.
- Outcome: immutable `audit_log` row with actor, action, target, reason, correlation id and timestamp;
  audit rows cannot be updated or deleted through the application.
- Source: NFR-008.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Listing rules (FEAT-005)

### RULE-501 — Listing content validity
- Trigger: draft save and publish.
- Outcome: title 5–120 chars after trim; description 20–4000 chars, plain text (no HTML); category must
  exist and be active; condition ∈ {NEW, LIKE_NEW, GOOD, FAIR, FOR_PARTS}; sale mode ∈
  {FIXED_PRICE, AUCTION}. Violations → `400 MARKETPLACE_VALIDATION_FAILED`.
- Source: SRC-1 "product description".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-502 — Price terms
- Trigger: draft save and publish.
- Outcome:
  - `FIXED_PRICE`: `priceMinor` between 100 (1.00 EUR) and 100 000 000 (1 000 000.00 EUR).
  - `AUCTION`: `startPriceMinor` ≥ 1; optional `reservePriceMinor` ≥ `startPriceMinor`;
    optional `buyNowPriceMinor` ≥ `startPriceMinor + minIncrementMinor` and, when a reserve is set,
    `buyNowPriceMinor` ≥ `reservePriceMinor`; `minIncrementMinor` between 1 and 100 000
    (1 000.00 EUR).
  - Violations → `400 MARKETPLACE_INVALID_PRICE_TERMS`.
- Source: SRC-1 "product price"; "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-503 — Auction window
- Trigger: draft save and publish of an auction.
- Outcome: `endsAt` must be between now + 1 hour and now + 30 days; `startsAt` is the publish moment.
  Violations → `400 MARKETPLACE_INVALID_AUCTION_WINDOW`.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-504 — Publication prerequisites
- Trigger: publish.
- Outcome: listing must be `DRAFT` and owned by the actor; seller account must be `ACTIVE`; at least one
  image must be attached; RULE-501…RULE-503 must pass. Otherwise
  `422 MARKETPLACE_LISTING_NOT_PUBLISHABLE` with a list of failed prerequisites.
- Source: SRC-1 "picture upload".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-505 — Listing state machine
- Trigger: lifecycle commands.
- Outcome: `DRAFT → ACTIVE` (publish); `ACTIVE → ARCHIVED` (seller archive); `ACTIVE → SUSPENDED`
  (moderation hide) and `SUSPENDED → ACTIVE` (moderation restore); `ACTIVE → SOLD` (order created);
  `ACTIVE → EXPIRED` (auction closed unsold or payment expired); `SOLD → ACTIVE` only when a
  fixed-price order is cancelled or expires unpaid (the reservation is released, RULE-808).
  `ARCHIVED`, `EXPIRED` and a paid `SOLD` are terminal for listing edits; a seller may duplicate an
  archived listing into a new draft. Illegal transitions → `409 MARKETPLACE_INVALID_STATE_TRANSITION`.
- Source: marketplace workflow.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-506 — Edit authority
- Trigger: edit/archive request.
- Outcome: only the owning seller may edit content, prices, images or archive. Moderators/admins may
  only suspend/restore; content edits by them → `403 MARKETPLACE_NOT_OWNER`.
- Source: SRC-1 "RBAC"; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-507 — Auction term immutability
- Trigger: edit of an auction listing that already has ≥ 1 bid.
- Outcome: `saleMode`, `startPriceMinor`, `reservePriceMinor`, `buyNowPriceMinor`, `minIncrementMinor` and
  `endsAt` become immutable (`409 MARKETPLACE_AUCTION_TERMS_LOCKED`); title, description, images and category
  may still change and create a revision.
- Source: fairness; SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-508 — Concurrent edits
- Trigger: any versioned update, archive, publish or comment edit with a stale `version`.
- Outcome: `409 MARKETPLACE_VERSION_CONFLICT`; no partial write.
- Source: NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-509 — Listing retention vs. orders
- Trigger: delete/archive.
- Outcome: listings are never hard-deleted while an order references them; sellers archive instead.
  Archiving is refused with `409 MARKETPLACE_LISTING_HAS_ACTIVE_ORDER` while an order is
  `AWAITING_PAYMENT` or `PAID`; after the order is cancelled or expires, archiving succeeds. A `DRAFT`
  with no order may be hard-deleted. Images of a hard-deleted draft are removed from storage.
- Source: NFR-001, NFR-012; Q-024.
- Approval: approved by Product Owner 2026-12-13 (baseline-4).

### RULE-510 — Image acceptance and local storage
- Trigger: upload request and completion.
- Outcome: content types `image/jpeg`, `image/png`, `image/webp`, verified by magic bytes; ≤ 5 MiB each;
  ≤ 8 images per listing; minimum 400×400 px, maximum 6000×6000 px; one image is `primary`. The validated
  bytes are written to the application's local media directory under a server-generated relative path; the
  relative path is stored in the database. Path traversal, absolute paths and user-supplied filenames are
  rejected. Rejection → `400 MARKETPLACE_UNSUPPORTED_IMAGE` / `413 MARKETPLACE_IMAGE_TOO_LARGE`.
- Source: SRC-2 "Images stored on the drive with the path in the database"; SRC-1 "picture upload".
- Approval: image count, primary and ordering confirmed by Product Owner (Q-023, 2026-12-13); local
  storage confirmed by Product Owner (Q-018, 2026-12-13).

### RULE-511 — Upload authorization
- Trigger: upload request.
- Outcome: only an authenticated `ACTIVE` user holding `SELLER` may upload; the relative storage path is
  server-generated and scoped to the user; a completed upload is owned by the uploader and can only be
  attached to a listing owned by that user. The file is served only through an authorized media endpoint
  or a static path that cannot expose another user's unattached upload.
- Source: SRC-2 "To be a seller user has to be registered" and local image storage; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-512 — Image lifecycle
- Trigger: listing archive/delete, image removal, erasure.
- Outcome: images detached from a listing are deleted from the local media directory within 24 h; deleting
  a listing deletes its files; an erased user's listing images are deleted at anonymization. The database
  path is removed in the same transaction that detaches the image.
- Source: NFR-001, SRC-2 local image storage.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-513 — Seller capability
- Trigger: listing create, edit, publish or archive.
- Outcome: only an authenticated `ACTIVE` user holding `SELLER` may create or publish a listing; the
  owner check still applies to edit and archive. A user without `SELLER` receives
  `403 MARKETPLACE_FORBIDDEN`; admins do not bypass listing ownership or mutate listing data.
- Source: SRC-2 "RBAC with admin, moderator, seller roles" and "to be a seller user has to be registered".
- Approval: confirmed by Product Owner (Q-020, 2026-12-13).

## Catalog rules (FEAT-006)

### RULE-601 — Public visibility
- Trigger: catalog and detail reads.
- Outcome: anonymous and authenticated visitors see only `ACTIVE` listings, plus `SOLD`/`EXPIRED`
  listings in detail view when reached from a historical link (marked with final state and final price).
  `DRAFT`, `SUSPENDED`, `ARCHIVED` are never visible to non-owners; non-owner access to a hidden listing
  returns `404 MARKETPLACE_NOT_FOUND`.
- Source: SRC-1 "buyer can be anonymous".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-602 — Data exposed to anonymous visitors
- Trigger: public read.
- Outcome: seller display name, city (optional), listing content and images; no internal ids of other
  users and no moderation details. The seller's email and phone are included **only when the seller has
  enabled contact sharing** (RULE-906); otherwise they are absent from the response.
- Source: SRC-1 "contact details"; NFR-001; Product Owner decision Q-006.
- Approval: confirmed by Product Owner (Q-006 and Q-015, 2026-12-11/2026-12-13).

### RULE-603 — Pagination
- Trigger: list endpoints.
- Outcome: `page` (0-based) and `size` (default 20, max 100); response includes `totalElements`,
  `totalPages`, `page`, `size`; ordering is deterministic and total: "newest" = created_at desc, id desc;
  "ending soon" = ends_at asc, id asc; "price asc" = current price asc, id asc; "price desc" = current
  price desc, id desc. Current price is the high bid when present, otherwise the fixed or start price. An
  unknown sort value returns `400 MARKETPLACE_INVALID_FILTER`.
- Source: NFR-002.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-604 — Search semantics
- Trigger: catalog search.
- Outcome: query trimmed; < 2 characters → no keyword filter (browse); matching is case-insensitive
  full-text over title (weight A) and description (weight B), with prefix matching for the last token.
  Filters: category slug, sale mode, min/max price (minor units), auction state, and optional
  `postedFrom`/`postedTo` dates (inclusive, evaluated on `published_at` in UTC). Invalid filter values or
  a `postedFrom` later than `postedTo` → `400 MARKETPLACE_INVALID_FILTER`.
- Source: SRC-2 "Search products by category, name (title), date posted, price range"; SRC-1 "product
  description"; NFR-002.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-605 — Auction display semantics
- Trigger: catalog card / detail of an auction.
- Outcome: shows current high bid (or start price when no bids), bid count, `endsAt` and derived
  `timeRemainingSeconds` computed server-side; reserve is shown as "reserve not met" only when the seller
  enabled a reserve and the current high bid is below it. Reserve amount itself is never exposed.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Auction rules (FEAT-007)

### RULE-701 — Minimum acceptable bid
- Trigger: bid submission.
- Outcome: with no bids, amount ≥ `startPriceMinor`; with bids, amount ≥ current high +
  `minIncrementMinor`. Below → `409 MARKETPLACE_BID_TOO_LOW` including `minimumAcceptableAmountMinor`.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-702 — Self-bidding prohibited
- Trigger: bid or buy-now by the seller.
- Outcome: `403 MARKETPLACE_SELF_BIDDING`. Collusion through a third-party account is out of scope
  (not detectable in baseline 1).
- Source: fairness.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-703 — Bidder eligibility
- Trigger: bid.
- Outcome: actor must be authenticated, `ACTIVE`, not `SUSPENDED`; email verification is not required in
  baseline-4, and registration validates email syntax only (Q-028).
- Source: SRC-1 "authentication and authorization"; Q-028.
- Approval: confirmed by Product Owner (Q-028, 2026-12-13).

### RULE-704 — Auction open window
- Trigger: bid or buy-now.
- Outcome: listing `ACTIVE`, auction status `OPEN`, `now ≥ startsAt` and `now < endsAt`. Outside →
  `409 MARKETPLACE_AUCTION_CLOSED`.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-705 — Bids are final
- Trigger: bid retraction request.
- Outcome: not supported in baseline 1; no endpoint exists. A winning bidder is obliged to pay
  (RULE-803).
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-706 — Winner determination
- Trigger: auction reaches `endsAt`.
- Outcome: if the highest bid ≥ reserve (or no reserve) → winner is that bidder, listing `SOLD`, order
  created for the winning amount. If below reserve → no winner, auction `CLOSED_UNSOLD`, listing
  `EXPIRED`.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-707 — Buy-now on an auction
- Trigger: buy-now request on an auction with `buyNowPriceMinor` set.
- Outcome: purchase at `buyNowPriceMinor`; auction closes `CLOSED_SOLD` immediately; all other bids are
  `OUTBID`; order created for the buyer. Buy-now is unavailable once the auction has closed or when no
  buy-now price exists (`409 MARKETPLACE_BUY_NOW_UNAVAILABLE`).
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-708 — Unsold auction
- Trigger: close without reserve met or without bids.
- Outcome: listing `EXPIRED`, no order, no fees, no relist in baseline 1.
- Source: SRC-1 "bidding system".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-709 — Bid concurrency
- Trigger: two bids arrive concurrently for one auction.
- Outcome: serialized per auction; exactly one becomes the high bid; the other either succeeds against
  the new high bid (if it still satisfies RULE-701) or fails with `409 MARKETPLACE_BID_OUTBID` including
  the new high amount. No lost updates; `bid_count` equals the number of accepted bids.
- Source: NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-710 — Single, idempotent close
- Trigger: scheduler run (every 30 s).
- Outcome: each due auction is claimed atomically and closed exactly once; closing is idempotent under
  retry and after restart; a suspended or archived listing closes as `CLOSED_UNSOLD`.
- Source: ADR-006; RULE-706, RULE-709; NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-713 — Real-time auction events
- Trigger: bid accepted, auction closed, buy-now.
- Outcome: the server publishes a `bid` or `closed` event to clients subscribed to the listing's event
  stream. Event payloads contain only public auction state (current high bid, bid count, `endsAt`,
  status) and masked bidder names; email, phone and user ids are never included. Delivery is best-effort;
  the REST API remains the source of truth and clients fall back to polling when the stream is
  unavailable.
- Source: SRC-2 "Live bids should be handled in real time (events)".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Order and payment rules (FEAT-008)

### RULE-801 — Order origin
- Trigger: buy-now (fixed price or auction) or auction close with winner.
- Outcome: order records listing, buyer, seller, sale mode, item price, fee (0 in baseline 1), total,
  currency `EUR`, `paymentDueAt = createdAt + 48 h`.
- Source: SRC-1 "mimics the monetary transactions".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-802 — At most one active order per listing
- Trigger: any purchase attempt.
- Outcome: a listing has at most one **active** order (`AWAITING_PAYMENT`, `PAID`, `COMPLETED`); a second
  purchase while an active order exists → `409 MARKETPLACE_ALREADY_SOLD`. Cancelled and expired orders
  remain as history and do not block resale.
- Source: NFR-012; Q-024.
- Approval: confirmed by Product Owner (Q-024, 2026-12-13).

### RULE-803 — Payment window
- Trigger: order created.
- Outcome: `AWAITING_PAYMENT` for 48 h; buyer may pay or cancel; on expiry the order becomes `EXPIRED`.
  A fixed-price listing returns to `ACTIVE`; an auction listing becomes `EXPIRED`. The seller is informed
  in the UI. No second-chance offer in baseline-4.
- Source: SRC-1 "mimics the monetary transactions"; Q-025.
- Approval: confirmed by Product Owner (Q-025, 2026-12-13).

### RULE-804 — Simulated payment
- Trigger: `POST /api/v1/orders/{id}/payment`.
- Outcome: deterministic success; `payment` row with `provider=SIMULATED`, `status=CAPTURED`; order
  `PAID`; listing `SOLD`; ledger entries: buyer debit `total`, seller credit `total - fee`, platform
  credit `fee` (fee = 0); ledger balances sum to zero per order. No external call is made.
- Source: SRC-1 "no payment API integration".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-805 — No self-purchase
- Trigger: buy-now or bid by the listing owner.
- Outcome: `403 MARKETPLACE_SELF_PURCHASE` (buy-now) / `403 MARKETPLACE_SELF_BIDDING` (bid).
- Source: fairness.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-806 — Price composition
- Trigger: order total computation.
- Outcome: `total = itemPrice + fee`, fee = 0 (no shipping, no tax in baseline 1). Displayed breakdown
  shows item price and total; a non-zero fee requires a change request (EXC-07).
- Source: SRC-1; EXC-02, EXC-07.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-807 — Completion
- Trigger: buyer confirms receipt, or 14 days after `PAID`.
- Outcome: order `COMPLETED`; `completedAt` set. Completion is idempotent.
- Source: marketplace workflow.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-808 — Cancellation
- Trigger: buyer cancels an `AWAITING_PAYMENT` order, or payment window expires.
- Outcome: order `CANCELLED`/`EXPIRED` with reason; listing `EXPIRED` (auction) or back to `ACTIVE`
  (fixed price, so the seller can sell again). The cancelled/expired order remains historical and does not
  block a later order. A seller cannot cancel a `PAID` order in baseline-4 (no refunds, EXC-01) — recorded
  as a policy gap in Q-003.
- Source: SRC-1 "mimics the monetary transactions"; Q-024, Q-025.
- Approval: confirmed by Product Owner (Q-024/Q-025, 2026-12-13).

### RULE-809 — Ledger immutability
- Trigger: any ledger write.
- Outcome: append-only; no update or delete API; entries are unique per (order, account, entry type).
- Source: NFR-012.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-810 — Rating eligibility
- Trigger: rating submission.
- Outcome: only the buyer of a `COMPLETED` order may rate the listing once, with 1–5 stars and no free
  text. A second rating for the same order → `409 MARKETPLACE_DUPLICATE_RATING`; a rating before
  `COMPLETED` → `409 MARKETPLACE_RATING_NOT_ALLOWED`; a non-buyer → `403 MARKETPLACE_FORBIDDEN`.
  Buyer ≠ seller makes self-rating impossible.
- Source: SRC-2 "Product should have an image, title, description, price, rating".
- Approval: confirmed by Product Owner (Q-016, 2026-12-13).

### RULE-811 — Rating display
- Trigger: listing card and listing detail read.
- Outcome: the listing shows the average of all ratings to one decimal place and the rating count; with no
  ratings the `rating` field is `null`. Ratings are immutable and are not deleted in baseline-4. The
  rater's identity is never exposed.
- Source: SRC-2 "Product should have … rating"; Q-031.
- Approval: confirmed by Product Owner (Q-016/Q-031, 2026-12-13).

## Inquiry rules (FEAT-009)

### RULE-901 — Thread scope
- Trigger: buyer opens an inquiry.
- Outcome: one thread per (listing, buyer); reopening a closed thread returns the existing thread;
  participants are exactly the listing seller and the buyer.
- Source: SRC-1 "contact details".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-902 — Contact-detail exposure
- Trigger: display of seller/buyer contact data.
- Outcome: three distinct cases.
  1. Seller has **enabled contact sharing** (RULE-906): the public listing detail returns the seller's
     email and phone to every caller, anonymous included.
  2. Seller has **not enabled** sharing: only display name and city are exposed; the buyer must use an
     inquiry thread (RULE-901) and contact details stay hidden.
  3. After an order reaches `PAID` or `COMPLETED`: each party sees the counterparty's email and phone on
     the order page, independent of the public sharing setting.
  Inquiry endpoints never return email or phone in any case.
- Source: SRC-1 "contact details"; NFR-001; Product Owner decision Q-006.
- Approval: confirmed by Product Owner (Q-006 and Q-015, 2026-12-11/2026-12-13).

### RULE-906 — Seller contact-sharing consent
- Trigger: seller enables or disables contact sharing; public listing read.
- Outcome: `contactSharingEnabled` is an account setting, default **off**, changed only by the seller.
  Enabling records a `CONTACT_SHARING` consent row with timestamp and document version; disabling sets
  `revokedAt` and takes effect on the next request (no cache longer than 60 s). Enabling is never implied
  by publishing a listing, by an order, or by a moderator action. The setting and every change are
  audited. A suspended or erased account never exposes contact details.
- Exceptions: after an order is `PAID`, RULE-902 case 3 applies regardless of this setting.
- Example: seller enables sharing → anonymous visitor sees `seller.email` and `seller.phone` on the
  listing detail; seller disables → the same response omits both fields.
- Source: Product Owner decision Q-006; NFR-001.
- Approval: confirmed by Product Owner (Q-006 and Q-015, 2026-12-11/2026-12-13).

### RULE-903 — Message content
- Trigger: send message.
- Outcome: 1–2000 characters after trim; HTML tags are rejected (`400 MARKETPLACE_INVALID_MESSAGE`);
  rate limit RULE-106; message stored with sender, thread and timestamp; no editing, no deletion in
  baseline 1 (except by erasure).
- Source: SRC-1 "contact details"; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-904 — Thread state
- Trigger: seller closes thread; new message on closed thread.
- Outcome: closed thread is read-only for both parties (`409 MARKETPLACE_THREAD_CLOSED`); participants
  can still read history.
- Source: marketplace workflow.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-905 — Thread confidentiality
- Trigger: any read of messages.
- Outcome: only the two participants may read. Baseline-4 exposes no admin message-read endpoint;
  moderators and admins cannot read message bodies. If investigation access is added later, it must be
  admin-only and audited (RULE-405).
- Source: NFR-001.
- Approval: confirmed by Product Owner (Q-033, 2026-12-13).

## Moderation rules (FEAT-010)

### RULE-1001 — Reporting
- Trigger: authenticated user reports a listing.
- Outcome: reason code ∈ {PROHIBITED_ITEM, FRAUD, MISLEADING, OFFENSIVE, SPAM, OTHER}; details 0–1000
  chars; one `OPEN` report per (reporter, listing) (`409 MARKETPLACE_DUPLICATE_REPORT`); a seller cannot
  report their own listing.
- Source: SRC-1 "moderator" role.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1002 — Listing takedown
- Trigger: moderator hides a listing.
- Outcome: listing `SUSPENDED`, hidden from catalog, bids and buy-now rejected, open auction cancelled
  without winner; reason code required; seller sees the state and reason on their listing page.
- Source: SRC-1 "moderator".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1003 — User suspension
- Trigger: moderator suspends a user.
- Outcome: RULE-404 applies; reason required; self-suspension and suspending an `ADMIN` are forbidden
  (`403 MARKETPLACE_FORBIDDEN_TARGET`). Only `ADMIN` may suspend a `MODERATOR`.
- Source: SRC-1 "moderator".
- Approval: confirmed by Product Owner (Q-004 and Q-022, 2026-12-13).

### RULE-1004 — Immutable moderation audit
- Trigger: every moderation action.
- Outcome: `moderation_action` + `audit_log` rows; no update/delete; visible to moderators and admins.
- Source: NFR-008.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1005 — Report resolution
- Trigger: moderator resolves a report.
- Outcome: `OPEN → ACTIONED` (a moderation action was taken) or `OPEN → DISMISSED` (with reason);
  resolution records one `moderation_action` with `target_type = REPORT`, `target_id = report id`,
  `action = RESOLVE_REPORT`, resolver and timestamp; resolved reports cannot be reopened.
- Source: SRC-1 "moderator".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1006 — Conflict of interest
- Trigger: moderator acts on their own listing, own report or own comment.
- Outcome: `403 MARKETPLACE_SELF_MODERATION`; another moderator/admin must act. Self-suspension is governed
  by RULE-1003 and returns `403 MARKETPLACE_FORBIDDEN_TARGET`.
- Source: fairness.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1007 — Restore
- Trigger: moderator restores a suspended listing or user.
- Outcome: listing → `ACTIVE` (unless its auction window expired, then `EXPIRED`); user → `ACTIVE` with
  sessions still revoked (must log in again).
- Source: SRC-1 "moderator".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Comment rules (FEAT-014)

### RULE-1401 — Comment content
- Trigger: comment creation.
- Outcome: actor must be authenticated and `ACTIVE`; body 1–1000 characters after trim, plain text, HTML
  rejected (`400 MARKETPLACE_INVALID_MESSAGE`); the listing must be `ACTIVE`, `SOLD` or `EXPIRED` and
  publicly visible; a comment on a hidden listing returns `404 MARKETPLACE_NOT_FOUND`; rate limit
  RULE-106 (20/h/user).
- Source: SRC-2 "Moderators should be able to … delete comments"; NFR-001.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

### RULE-1402 — Comment visibility
- Trigger: public comment read.
- Outcome: comments on `ACTIVE`, `SOLD` and `EXPIRED` listings are public with the author's display name
  and timestamp; email, phone and user ids are never exposed. Comments on `DRAFT`, `SUSPENDED` and
  `ARCHIVED` listings are not public (non-owner read → `404`). Soft-deleted comments are omitted.
- Source: SRC-2 "delete comments"; SRC-1 "contact details"; NFR-001.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

### RULE-1403 — Comment authorship
- Trigger: author edits or deletes a comment.
- Outcome: the author may edit their own visible comment within 15 minutes; the body is revalidated, the
  `version` is required and incremented, and `edited_at` is set; editing after 15 minutes or editing a
  deleted comment returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`. The author may soft-delete their own
  comment at any time; `deleted_at` is set, `deleted_by` records the actor, and the body is no longer
  returned. Repeating the delete is idempotent (`204`) and writes no second row. No hard delete in
  baseline-4.
- Source: SRC-2 "delete comments"; Q-017.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13; edit window added 2026-12-13).

### RULE-1404 — Moderator comment deletion
- Trigger: moderator deletes a comment.
- Outcome: `MODERATOR`/`ADMIN` only; reason code required; soft delete with `deleted_by`, `deleted_at`
  and a `DELETE_COMMENT` moderation action plus an immutable `audit_log` row. RULE-1006 conflict-of-interest
  applies: a moderator may not use moderation powers on their own comment (author self-delete remains
  available).
- Source: SRC-2 "Moderators should be able to … delete comments"; SRC-1 "moderator".
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

### RULE-1405 — Comment retention and erasure
- Trigger: listing deletion, user erasure, retention job.
- Outcome: comments are never hard-deleted in baseline-4. A listing with comments cannot be hard-deleted;
  the comments are soft-deleted first. The minimum retention is 24 months; no automated hard delete runs in
  baseline-4. On erasure the author link is pseudonymized, the display name becomes "Deleted user", and the
  author's comments are soft-deleted.
  Comment bodies never appear in telemetry.
- Source: SRC-2 comments; NFR-001; RULE-1303; Q-029.
- Approval: confirmed by Product Owner (Q-017/Q-029, 2026-12-13).

### RULE-1406 — Comment listing state
- Trigger: public comment read or comment creation.
- Outcome: comments are public only for `ACTIVE`, `SOLD` and `EXPIRED` listings. `DRAFT`, `SUSPENDED` and
  `ARCHIVED` listings do not expose comments and reject new comments with `404 MARKETPLACE_NOT_FOUND`.
- Source: SRC-2 "delete comments"; NFR-001.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

### RULE-1407 — Comment rate limit
- Trigger: comment creation.
- Outcome: at most 20 comments per authenticated user per rolling hour (RULE-106); the 21st returns
  `429 MARKETPLACE_RATE_LIMITED` with `Retry-After` and is not stored.
- Source: SRC-2 comments; NFR-001.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

### RULE-1408 — Comment privacy
- Trigger: public comment read or telemetry emission.
- Outcome: only the author's display name and timestamp are public; email, phone and user ids are never
  exposed. Comment bodies never appear in telemetry. Erasure follows RULE-1405.
- Source: SRC-2 comments; NFR-001.
- Approval: confirmed by Product Owner (Q-017, 2026-12-13).

## Banner rules (FEAT-011)

### RULE-1101 — Slots and ordering
- Trigger: banner creation.
- Outcome: slot ∈ {HOME_HERO, CATALOG_SIDE, LISTING_DETAIL}; `HOME_HERO` shows one banner (lowest
  `priority` value wins); `CATALOG_SIDE` and `LISTING_DETAIL` show up to 3 ordered by ascending priority;
  ties are broken by newest first.
- Source: SRC-1 "basic marketing web banner module".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1102 — Admin-only management
- Trigger: banner CRUD.
- Outcome: only `ADMIN`; moderators and users → `403 MARKETPLACE_FORBIDDEN`.
- Source: SRC-1 "RBAC".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1103 — Active window
- Trigger: public banner read.
- Outcome: only `active = true` banners with `startsAt ≤ now < endsAt` are served; `endsAt` must be after
  `startsAt`; a banner may be scheduled in the future and deactivated at any time.
- Source: SRC-1 "marketing banner".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1104 — Banner target
- Trigger: create/update.
- Outcome: `targetUrl` must be an absolute `https://` URL ≤ 2048 chars; image must satisfy RULE-510;
  `altText` 5–200 chars required for accessibility (NFR-009).
- Source: SRC-1 "marketing banner"; NFR-009.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1105 — Banner measurement
- Trigger: banner rendered or clicked.
- Outcome: impression and click counters aggregated per banner per UTC day in `banner_daily_stat`;
  no cookie, fingerprint or IP stored; click endpoint returns `302` to the target and counts only
  `active` banners.
- Source: SRC-1 "telemetry metrics"; NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1106 — Banner deletion
- Trigger: admin deletes a banner.
- Outcome: soft delete (`active=false`, `deleted_at` set) to keep statistics; image removed from local
  storage after 30 days.
- Source: NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1107 — Banner click cap
- Trigger: banner serving and click counting.
- Outcome: `maxClicks` is optional (null = no cap; otherwise ≥ 1). Each anonymous click increments an
  aggregate per-banner counter; no user identifier, cookie, fingerprint or per-user deduplication is
  stored. Once total clicks reach `maxClicks`, the banner is no longer served and click redirects return
  `404`. Existing statistics remain.
- Source: SRC-2 "banners … criteria of date range or total clicks"; Product Owner Q-021.
- Approval: confirmed by Product Owner (Q-021, 2026-12-13).

## Telemetry rules (FEAT-012)

### RULE-1201 — No PII in telemetry
- Trigger: any metric, log or trace emission.
- Outcome: forbidden fields: email, phone, password, tokens, message bodies, full names, IP addresses
  (IPs may be counted only in aggregate; per-request logs use a truncated hash), listing descriptions.
  A unit test scans emitted log fields against a deny-list.
- Source: SRC-1 "telemetry metrics" + "GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1202 — Business metric aggregation
- Trigger: domain events (registration, listing published, bid accepted, order paid, banner impression/click).
- Outcome: daily counters in `metric_daily` (`metric_name`, `stat_date`, `value`), idempotent upsert;
  the admin dashboard reads these counters, never raw personal rows.
- Source: SRC-1 "telemetry metrics".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1203 — Dashboard access
- Trigger: admin dashboard request.
- Outcome: `ADMIN` only; aggregated data only; `MODERATOR` and `USER` → `403`.
- Source: SRC-1 "RBAC".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1204 — Retention of operational data
- Trigger: scheduled retention job (daily).
- Outcome: application logs 90 days; `audit_log` and `moderation_action` 24 months; `metric_daily`
  24 months; expired rows deleted in batches. Retention periods are confirmed by Q-005.
- Source: NFR-001; Q-005.
- Approval: confirmed by Product Owner (Q-005, 2026-12-13).

### RULE-1205 — Correlation
- Trigger: every request.
- Outcome: `X-Correlation-Id` accepted or generated (UUID); echoed in the response and in every log line
  for that request; included in `problem+json.instance` for support.
- Source: NFR-008.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

## Privacy rules (FEAT-013)

### RULE-1301 — Consent records
- Trigger: registration, consent withdrawal, privacy-document version change.
- Outcome: `consent_record` rows for `TERMS`, `PRIVACY`, `MARKETING` and `CONTACT_SHARING` with document
  version and timestamp; withdrawal of `MARKETING` or `CONTACT_SHARING` is immediate and does not block
  account use; withdrawal of `TERMS`/`PRIVACY` requires account closure.
- Source: SRC-1 "EU GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1302 — Data export
- Trigger: authenticated export request.
- Outcome: ZIP archive containing `data.json` with profile, consents, listings, bids, orders, ratings,
  comments, inquiries, reports and audit entries about the user; generated asynchronously; download link
  valid 24 h; one request per 24 h (`429 MARKETPLACE_EXPORT_THROTTLED`).
- Source: SRC-1 "EU GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1303 — Erasure with anonymization
- Trigger: erasure request.
- Outcome: account → `PENDING_DELETION` for 30 days (cancellable; login allowed only to cancel or log out);
  then personal fields replaced (email → non-routable placeholder derived from a hash, display name
  "Deleted user", phone/city null, password null, listings archived and images deleted, inquiry messages
  soft-deleted without mutating their bodies, reports pseudonymized), `anonymized_at` set, status
  `DELETED`. Financial records (orders, payments, ledger) are retained with the pseudonymous user id.
  Erasure of the last active `ADMIN` is rejected (`409 MARKETPLACE_LAST_ADMIN`) and changes nothing.
- Source: SRC-1 "EU GDPR"; Q-030.
- Approval: confirmed by Product Owner (Q-030, 2026-12-13).

### RULE-1304 — Erasure with open obligations
- Trigger: erasure request while the user has a `PAID` order or an open auction.
- Outcome: request accepted but anonymization deferred until obligations resolve, with a maximum deferral
  of 90 days; the user is informed of the reason. Any `AWAITING_PAYMENT` orders are cancelled first and do
  not by themselves defer anonymization.
- Source: NFR-001.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1305 — Access control on personal data
- Trigger: any read of another user's personal data.
- Outcome: only self, counterparty-after-payment (RULE-902), and `ADMIN` for documented investigations
  (audited). Moderators see only display name and moderation history.
- Source: SRC-1 "GDPR"; RULE-403.
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1306 — Data minimization in the model
- Trigger: schema design.
- Outcome: no date of birth, national id, address or payment instrument is collected; phone is optional
  and used for order fulfilment after payment and for public display only when the seller enables contact
  sharing; marketing and contact-sharing consent are optional and separately recorded.
- Source: SRC-1 "GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1307 — Breach and subject-request evidence
- Trigger: privacy request handling.
- Outcome: every privacy request and its completion is recorded in `privacy_request` and `audit_log`
  with timestamps, enabling the statutory 30-day response evidence. An erasure request may be set to
  `DEFERRED` by the erasure flow (RULE-1304); the admin PATCH accepts `REQUESTED` to `COMPLETED` or
  `CANCELLED`, and the job may complete a `DEFERRED` request. `COMPLETED` and `CANCELLED` are terminal and
  a later transition returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`. Admin responses never include
  export contents.
- Source: SRC-1 "GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).

### RULE-1308 — Secure transport and secrets
- Trigger: deployment.
- Outcome: TLS terminated in front of the app; `Secure` cookies; database credentials and JWT secret from
  environment/secret store; no secret in Git; tokens never logged.
- Source: SRC-1 "GDPR".
- Approval: approved by Product Owner 2026-12-13 (baseline-3).
