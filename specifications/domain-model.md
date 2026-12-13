# Domain model

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval** (revision r5: order lifecycle, comment, rating and privacy remediation)
- Author: BA role pass; persistence realization owned by Database Expert (`database.md`).
- This document describes business concepts, ownership and invariants. It deliberately avoids tables,
  types and framework details.

## 1. Bounded contexts

| Context | Responsibility | Owns |
|---|---|---|
| Identity | Accounts, credentials, sessions, consent | `Account`, `Session`, `Consent` |
| Access control | Roles and privileged operations | `RoleGrant` |
| Selling | Listings, media, categories | `Listing`, `ListingImage`, `Category` |
| Catalog | Public discovery views over listings | read model only |
| Trading | Auctions, bids, orders, payments, ledger, ratings | `Auction`, `Bid`, `Order`, `Payment`, `LedgerEntry`, `Rating` |
| Communication | Buyer–seller inquiries | `Inquiry`, `Message` |
| Community | Public listing comments and their moderation | `Comment` |
| Trust & safety | Reports, moderation actions, audit | `Report`, `ModerationAction`, `AuditEntry` |
| Marketing | Promotional banners and their statistics | `Banner`, `BannerStatistic` |
| Insight | Aggregated business metrics | `DailyMetric` |
| Privacy | Data-subject requests and erasure | `PrivacyRequest` |

Contexts communicate through application services and explicit identifiers, never through shared mutable
entities. `Listing` is referenced by id from Trading, Communication and Trust & safety.

## 2. Core concepts

### 2.1 Account (aggregate root, Identity)
- Identity: `AccountId`. Natural key: normalised email (unique, case-insensitive).
- Attributes: email, password hash, display name, optional phone, optional city, **contact-sharing
  consent flag**, status, created, updated, email-verified timestamp (unused in baseline-4 per Q-028),
  anonymized timestamp.
- Status lifecycle: `ACTIVE → SUSPENDED → ACTIVE` (moderation) and
  `ACTIVE → PENDING_DELETION → DELETED` (privacy); `PENDING_DELETION → ACTIVE` on cancellation.
  A `PENDING_DELETION` account may authenticate only to cancel erasure (Q-026).
- Invariants:
  - an `ACTIVE` account always has a password hash and a display name;
  - a `DELETED` account has no personal data (email replaced by a non-routable placeholder, phone/city null);
  - a `SUSPENDED` account cannot authenticate (RULE-309);
  - a suspended account keeps its listings, but they are not publicly visible (RULE-404).
- Ownership: the account owns its profile; moderators/admins change only `status`, and only through
  moderation actions (audited).

### 2.2 Session (entity inside Identity)
- A refresh-token family; a `Session` is a chain of rotated refresh tokens.
- Invariants: at most one active token per session at a time; reuse of a consumed token invalidates the
  family; suspension and password change invalidate all sessions (RULE-305, RULE-309).

### 2.3 Consent (entity inside Identity)
- Records `TERMS`, `PRIVACY`, `MARKETING` and `CONTACT_SHARING` acceptance with document version and
  timestamp; the current `CONTACT_SHARING` state is mirrored on the account for fast projection.
- Invariants: `TERMS` and `PRIVACY` must be present and not withdrawn for an `ACTIVE` account; contact
  details are exposed publicly only while `CONTACT_SHARING` is granted and the account is `ACTIVE`
  (RULE-902, RULE-906).

### 2.4 RoleGrant (entity inside Access control)
- `role ∈ {SELLER, MODERATOR, ADMIN}`, granted to an account; `SELLER` is granted at registration,
  `MODERATOR`/`ADMIN` are granted by an admin, with timestamp and granter.
- `USER` is implicit and not stored as a grant.
- Invariants: at least one `ACTIVE` account holds `ADMIN` (RULE-402); only a `SELLER` may create or
  publish listings (RULE-401, RULE-511).

### 2.5 Category (aggregate root, Selling)
- Flat list (slug, name, sort order, active flag), seeded and maintained by admins.
- Invariants: slug unique; a listing must reference an active category at publish time.

### 2.6 Listing (aggregate root, Selling)
- Identity: `ListingId`. Owner: the seller (`AccountId`).
- Attributes: title, description, category, condition, sale mode, status, created/published/archived
  timestamps, version.
- Sale-mode terms (value objects):
  - `FixedPriceTerms(priceMoney)`;
  - `AuctionTerms(startPrice, reservePrice?, buyNowPrice?, minimumIncrement, endsAt)`.
- Status lifecycle: `DRAFT → ACTIVE → {SUSPENDED ⇄ ACTIVE} → {ARCHIVED | SOLD | EXPIRED}`, plus
  `SOLD → ACTIVE` when a fixed-price order is cancelled or expires unpaid (RULE-505, RULE-808).
- Invariants:
  - exactly one of the two term types is present, matching `saleMode`;
  - an `ACTIVE` listing has ≥ 1 image and exactly one primary image;
  - a `SOLD` or `EXPIRED` listing is immutable;
  - auction terms are immutable once a bid exists (RULE-507);
  - money values are positive minor-unit amounts (RULE-102, RULE-502).

### 2.7 ListingImage (entity inside Listing)
- Ordered images, one flagged primary; each references a server-generated relative local-media path and its
  verified content type, byte size and pixel dimensions.
- Invariants: ≤ 8 per listing; exactly one primary among ≥ 1 images; removing the primary promotes the
  next image (RULE-510).

### 2.8 Auction (entity inside Trading, one per auction listing)
- Attributes: start price, optional reserve, optional buy-now, minimum increment, start/end time,
  status, current high bid reference, accepted bid count, version.
- Status lifecycle: `SCHEDULED → OPEN → {CLOSED_SOLD | CLOSED_UNSOLD | CANCELLED}`.
- Invariants:
  - `OPEN` requires `now < endsAt` and listing `ACTIVE`;
  - `CLOSED_SOLD` always has exactly one winning bid and exactly one order;
  - `currentHighBid` is the maximum accepted bid amount; `bidCount` counts accepted bids (RULE-709).

### 2.9 Bid (entity inside Trading)
- Attributes: auction/listing, bidder, amount, placed timestamp, status `ACTIVE | OUTBID | WON | LOST`.
- Invariants: strictly increasing amounts per auction (a unique amount per auction is enforced); a bid
  never changes amount; at most one `ACTIVE` bid per auction; `WON` only on the closing bid;
  bidder ≠ seller (RULE-702).

### 2.10 Order (aggregate root, Trading)
- Identity: `OrderId`; at most one **active** order per listing. Cancelled and expired orders remain as
  history and do not block a later order (RULE-802, Q-024).
- Attributes: listing, buyer, seller, sale mode, item price, fee, total, currency, status,
  created/payment-due/paid/completed/cancelled timestamps, version, origin (`BUY_NOW | AUCTION_WIN`).
- Status lifecycle: `AWAITING_PAYMENT → PAID → COMPLETED`; `AWAITING_PAYMENT → {CANCELLED | EXPIRED}`.
- Invariants: buyer ≠ seller; `total = itemPrice + fee`; `PAID` requires exactly one captured payment;
  `COMPLETED` requires `PAID`; terminal states are immutable (RULE-801…RULE-808).

### 2.11 Payment (entity inside Order)
- Simulated capture record: provider `SIMULATED`, provider reference, amount, status
  `CAPTURED | FAILED` (only `CAPTURED` reachable in baseline-4), timestamp.
- Invariants: amount equals order total; at most one successful capture per order (idempotent, RULE-804).

### 2.12 LedgerEntry (entity inside Trading)
- Append-only money movement per order: account `BUYER | SELLER | PLATFORM`, direction `DEBIT | CREDIT`,
  amount.
- Invariants: entries for an order sum to zero; no update/delete (RULE-809).

### 2.13 Inquiry and Message (aggregate root, Communication)
- `Inquiry`: listing, buyer, seller, status `OPEN | CLOSED`, last activity timestamp.
- `Message`: sender, body, timestamp, read timestamp, soft-delete timestamp.
- Invariants: one inquiry per (listing, buyer); participants are exactly buyer and seller; a closed
  inquiry is read-only; message bodies are immutable. Erasure sets the soft-delete fields only and never
  changes the stored body (RULE-901, RULE-903, RULE-904, RULE-1303, Q-030).

### 2.14 Report and ModerationAction (Trust & safety)
- `Report`: listing, reporter, reason code, details, status `OPEN | ACTIONED | DISMISSED`, resolver.
- `ModerationAction`: moderator, target type `LISTING | USER | COMMENT | REPORT`, action
  `HIDE_LISTING | RESTORE_LISTING | SUSPEND_USER | UNSUSPEND_USER | DISMISS_REPORT | RESOLVE_REPORT | DELETE_COMMENT`,
  reason code, notes, timestamp.
- Invariants: one `OPEN` report per (reporter, listing); actions are immutable; a moderator cannot act on
  their own listing, report or account (RULE-1006); every action produces an audit entry (RULE-1004).

### 2.15 AuditEntry (Trust & safety, append-only)
- Actor, actor roles, action, target, reason, correlation id, timestamp, structured metadata.
- Invariants: append-only; never contains secrets, tokens or message bodies (RULE-1201).

### 2.16 Banner and BannerStatistic (Marketing)
- `Banner`: title, image, alt text, target URL, slot, active flag, priority, start/end window, creator.
- `BannerStatistic`: per banner per UTC day, impressions and clicks.
- Invariants: window valid (`endsAt > startsAt`); https target; alt text required; statistics contain no
  personal data (RULE-1101…RULE-1106).

### 2.17 DailyMetric (Insight)
- `(metricName, date) → integer value`, produced by idempotent increments from domain events.
- Invariants: no personal data; monotonic per day; retained per RULE-1204.

### 2.18 PrivacyRequest (Privacy)
- Type `EXPORT | ERASURE`, status `REQUESTED | COMPLETED | CANCELLED | DEFERRED`, timestamps, artifact
  reference for exports, deferral reason.
- Invariants: at most one open request per type per account; completion recorded in the audit log
  (RULE-1302, RULE-1303, RULE-1307).

### 2.19 Rating (entity inside Trading)
- Buyer's 1–5 star rating for a completed order; one per order, immutable; listing and buyer references.
- Invariants: only the buyer of a `COMPLETED` order may create it (RULE-810); it cannot be edited or
  deleted by the buyer or a moderator in baseline-4; the listing's public average and count are derived
  from all ratings (RULE-811, Q-031); the rater identity is never exposed.

### 2.20 Comment (aggregate root, Community)
- Public plain-text comment on a listing, with author, body, `createdAt`, `editedAt`, `version` and
  soft-delete fields.
- Status lifecycle: `VISIBLE → DELETED` (author or moderator); no hard delete in baseline-4 (Q-029).
- Invariants: body 1–1000 characters, plain text (RULE-1401); public only while the listing is `ACTIVE`,
  `SOLD` or `EXPIRED` (RULE-1402); the author may edit within 15 minutes with a matching `version`, and may
  soft-delete at any time (RULE-1403); moderator deletion requires a reason and writes a `DELETE_COMMENT`
  moderation action plus audit (RULE-1404); no email, phone or user id is exposed in public projections.

## 3. Cross-context invariants

| ID | Invariant | Enforced by |
|---|---|---|
| INV-01 | A listing has at most one active order; cancelled/expired orders remain historical. | partial unique active-order index; transactional state change |
| INV-02 | An auction produces at most one winner and at most one order. | auction close state transition guarded by row lock |
| INV-03 | Money is conserved per order: sum of ledger entries = 0. | ledger write inside the payment transaction |
| INV-04 | A suspended or archived listing accepts no bids or purchases. | state check under row lock |
| INV-05 | A user cannot transact with themselves (bid, buy). | ownership check before state change |
| INV-06 | Personal data never appears in telemetry, logs, banner statistics or metrics. | deny-list test, serialization review |
| INV-07 | Deleted accounts retain no personal data but keep pseudonymous financial records. | anonymization job + column nullability |
| INV-08 | Every privileged action is attributable to an actor and immutable. | append-only audit + moderation action rows |
| INV-09 | Seller contact details are public only while the seller's sharing consent is granted and the account is active. | consent check in the public projection + RULE-906 |
| INV-10 | A completed order produces at most one rating, from its buyer. | unique `order_rating.order_id`; order state check |
| INV-11 | Only a `SELLER` can create or publish a listing. | role check in the use case + `user_role` row |
| INV-12 | A deleted comment is never returned publicly, and moderator deletion is attributable. | soft-delete predicate + moderation action + audit |

## 4. Ownership and mutation matrix

| Concept | Creates | Mutates | Reads |
|---|---|---|---|
| Account | self (registration) | self (profile, password), moderator/admin (status) | self, admin |
| RoleGrant | system (SELLER at registration), admin (MODERATOR/ADMIN) | admin | all authenticated (own roles) |
| Listing | seller | seller (content/state), moderator (suspend/restore) | everyone (public projection) |
| Auction/Bid | system/seller, buyer (bids) | system (close) | everyone |
| Order | system | buyer (pay, cancel, confirm), system (expire, complete) | buyer, seller, admin |
| Rating | buyer | nobody (immutable) | everyone (aggregate only) |
| Comment | authenticated user | author (edit within 15 min, soft delete), moderator (soft delete) | everyone (visible only) |
| Inquiry/Message | buyer | participants | participants only; no admin message read |
| Report | user | moderator | moderator, admin, reporter (own) |
| Banner | admin | admin | everyone (active only) |
| PrivacyRequest | self | self (cancel), system (complete) | self, admin |

## 5. Terms used in code

- `Money` — value object `(amountMinor: long, currency: EUR)`, always ≥ 0 for prices and bids.
- `ListingStatus` — `DRAFT, ACTIVE, SUSPENDED, ARCHIVED, SOLD, EXPIRED`.
- `AuctionStatus` — `SCHEDULED, OPEN, CLOSED_SOLD, CLOSED_UNSOLD, CANCELLED`.
- `OrderStatus` — `AWAITING_PAYMENT, PAID, COMPLETED, CANCELLED, EXPIRED`.
- `AccountStatus` — `ACTIVE, SUSPENDED, PENDING_DELETION, DELETED`.
- `Role` — `USER, SELLER, MODERATOR, ADMIN`.
- `ContactSharing` — account-level consent that controls public exposure of email and phone (RULE-906).
- `Rating` — immutable 1–5 star value attached to a completed order and aggregated per listing.
- `Comment` — public plain-text listing comment with a soft-delete lifecycle.
