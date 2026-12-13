# Business specification — Marketplace platform

- Baseline: `marketplace-v2-baseline-4` (specification package revision r5, 2026-12-13: remediation of
  order lifecycle, privacy, moderation, comments, ratings, dependency ownership, and traceability).
- Status: **CANDIDATE — pending Product Owner approval**. `marketplace-v2-baseline-3` is the previously
  approved and frozen baseline; baseline-4 is the remediation candidate. See
  `specifications/decisions/remediation-decisions-2026-12-13.md`.
- Business content includes the SRC-2 v2 scope (ratings, comments, multiple images, contact-sharing
  consent) plus the Product Owner decisions Q-001…Q-033. Older baselines remain historical audit records.
- Source references: `SRC-1` — `specifications/source/marketplace-requirements-v1.md` (historical brief);
  `SRC-2` — `specifications/source/marketplace-requirements-v2-draft.md` (current v2 brief, takes precedence
  where the two differ)
- Owner: Product Owner (business scope, rules, policy); Software PM (consolidation)
- Produced by: same-session role passes (BA → UX/UI Expert DESIGN → Architect → Database Expert → Tech
  Lead → QA review). Provenance and its limits are recorded in `development/reports/handoffs.md`.

## 1. Product goal

A single web marketplace where private and professional users list products for sale, browse
without an account, bid in timed auctions or buy at a fixed price, and settle through a
**simulated** payment step that records money movement without contacting a payment provider.

Success for the MVP means: a seller can publish a listing with pictures, price and description; an
anonymous visitor can browse and inspect it; a logged-in buyer can bid or buy; the winning bid or
purchase produces a recorded order and simulated payment; moderators can act on abuse; admins can
manage roles and marketing banners; the platform exposes operational and business telemetry; and
personal data handling is documented and enforceable under GDPR.

## 2. Scope

### 2.1 In scope (MVP, baseline-4)

| Area | Included |
|---|---|
| Identity | Email/password registration, login, logout, password reset, session refresh; secure HttpOnly refresh cookie |
| Authorization | RBAC: `USER` (everyone), `SELLER` (granted on registration), `MODERATOR`, `ADMIN`; every registered user may buy and sell |
| Selling | Draft → publish → archive listing lifecycle; title, description, price, category, condition, rating display |
| Media | Multiple images per listing (max 8, one primary), validated type/size, stored on the local filesystem with the path in the database; gallery shows thumbnails and opens the full-size image only on click (SRC-2) |
| Buying | Anonymous browsing and listing detail; authenticated bidding and purchase |
| Auctions | Timed auctions with start price, optional reserve, optional buy-now, minimum increment, automatic close, real-time bid events (SRC-2) with polling fallback |
| Ratings | Buyer submits one 1–5 star rating per completed order; listing card/detail shows average and count |
| Comments | Authenticated users post plain-text comments on listings; moderators can soft-delete comments with an audit entry (SRC-2) |
| Money | Simulated payment, order lifecycle, internal ledger, no external payment provider |
| Contact | Buyer–seller inquiry threads; seller email/phone shown publicly **only when the seller consents to share** (Q-006) |
| Moderation | User reports, moderator hide/restore of listings, user suspension, comment deletion, immutable audit trail |
| Marketing | Admin-managed promotional banners with date-range scheduling, optional total-click cap, aggregated impression/click counts |
| Telemetry | Technical metrics (latency, errors) and business counters, PII-free; admin dashboard |
| Privacy | Consent records, self-service data export, account erasure with anonymization, retention jobs |
| Frontend | Responsive React TS single-page application for visitors, buyers, sellers, moderators, admins; light and dark mode; WCAG 2.2 AA |
| Security | Dependency vulnerability checks, DTO-only API surface, secure session cookies, rate limiting |

### 2.2 Explicit exclusions (baseline-4)

- Real payment processing, card storage, payouts to bank accounts, refunds to a payment instrument (EXC-01).
- Shipping, delivery tracking, addresses, tax/VAT calculation, invoices (EXC-02).
- Written reviews, favourites, recommendations, wishlists (EXC-03). Star ratings are in scope; free-text
  reviews are not.
- Automatic DDL generation (`hibernate.hbm2ddl.auto=create/update`) in any shared environment; Flyway
  migrations remain the schema delivery mechanism (A-15).
- Outbound email/SMS delivery: a mail port exists with a logging stub only (EXC-04).
- Multi-currency, multi-language, multi-region deployment (EXC-05).
- Native mobile apps; public third-party API; webhooks (EXC-06).
- Seller subscription plans, promoted listings, platform commission (EXC-07).
- Dispute resolution workflow beyond moderation of content and accounts (EXC-08).
- High-availability clustering; the auction scheduler runs as a single active instance (EXC-09).
- Historical/audit reporting beyond the admin dashboard and audit log query (EXC-10).

## 3. Actors and permissions

| Actor | Description | Key permissions |
|---|---|---|
| Visitor | Unauthenticated person | Browse catalog, search, view listing detail and banners, see seller contact details only when the seller consented to share them |
| User | Registered account (`USER`) | All visitor rights + bid, buy, create/manage own listings, message sellers, report listings, manage own profile and privacy requests |
| Seller | A `USER` acting on own listings | Create/edit/publish/archive own listings, answer inquiries, view own orders |
| Buyer | A `USER` acting on others' listings | Bid, buy now, pay (simulated), confirm receipt, open inquiries |
| Moderator | `USER` + `MODERATOR` | Review reports, hide/restore listings, suspend/unsuspend users, read moderation audit trail |
| Admin | `USER` + `ADMIN` | All moderator rights + grant/revoke roles, manage categories and banners, view telemetry dashboard |

Rules of combination: roles are additive; a user holds `USER` implicitly and may hold `MODERATOR`
and/or `ADMIN`. Any user may simultaneously be buyer and seller. A moderator may not moderate their
own listing or their own report (RULE-1006). `ADMIN` does not gain content-editing rights over other
sellers' listings (RULE-506).

## 4. Core workflows

### WF-1 Publish a listing (seller)
1. Seller registers/logs in.
2. Seller creates a draft: title, description, category, condition, sale mode (fixed price or auction),
   price terms.
3. Seller uploads one or more pictures; first picture is primary.
4. Seller publishes. Platform validates RULE-501…RULE-504 and makes the listing `ACTIVE` and publicly
   visible immediately (post-moderation, RULE-1001).
5. Seller may edit while `ACTIVE` (revision recorded) or archive it.

### WF-2 Buy at a fixed price (buyer)
1. Visitor opens an `ACTIVE` fixed-price listing.
2. Visitor must authenticate to buy.
3. Buyer confirms purchase → order `AWAITING_PAYMENT` with 48 h payment window.
4. Buyer completes simulated payment → order `PAID`, ledger entries recorded, listing `SOLD`.
5. Buyer confirms receipt (or 14 days elapse) → order `COMPLETED`.

### WF-3 Bid in an auction (buyer)
1. Buyer opens an `ACTIVE` auction listing showing current high bid, bid count, time remaining.
2. Buyer submits an amount meeting RULE-701.
3. Platform validates authentication, ownership, auction state and amount, then records the bid and
   marks the previous high bid `OUTBID`.
4. Buyer may buy now if the seller offered a buy-now price (RULE-707).
5. At `ends_at` the scheduler closes the auction: highest bid at or above reserve wins (RULE-706) and an
   order is created; otherwise the auction closes unsold (RULE-708).

### WF-4 Contact a seller (buyer)
1. If the seller enabled contact sharing, the listing detail already shows the seller's email and phone
   and the buyer may contact them directly (RULE-902 case 1, RULE-906).
2. Otherwise the authenticated buyer opens an inquiry thread and exchanges messages inside the platform
   (RULE-902 case 2); the seller decides whether to enable sharing at any time.
3. After the order is `PAID`, both parties see each other's contact details for fulfilment (RULE-902
   case 3).

### WF-5 Moderate abuse (moderator)
1. Any authenticated user reports a listing with a reason code.
2. Moderator reviews report and listing; may hide the listing, suspend the seller, or dismiss the report.
3. Every action is written to the immutable audit log; the seller sees the listing state and reason code.

### WF-6 Exercise privacy rights (user)
1. User downloads a copy of their data (JSON export).
2. User requests account erasure; account enters a 30-day grace period and can cancel.
3. After grace, a job anonymizes personal data while retaining pseudonymized financial records for the
   statutory period confirmed by Q-005 (RULE-1303).

### WF-7 Rate a completed purchase (buyer)
1. Buyer opens an order in `COMPLETED` state.
2. The UI offers a 1–5 star rating, one per order.
3. The server records the rating once and returns the updated listing average and count.
4. A second rating for the same order returns `409 MARKETPLACE_DUPLICATE_RATING`; rating before
   `COMPLETED` returns `409 MARKETPLACE_RATING_NOT_ALLOWED`.

### WF-8 Comment on a listing (user) and moderator deletion
1. An authenticated user opens an `ACTIVE`, `SOLD` or `EXPIRED` listing detail.
2. The user posts a plain-text comment (1–1000 characters); only the display name is public.
3. The comment appears in the listing's public comment list; the author may delete their own comment.
4. A moderator may soft-delete any comment with a reason; a `moderation_action` and `audit_log` row are
   written. A deleted comment is no longer public.
5. Comments on `DRAFT`, `SUSPENDED` or `ARCHIVED` listings are not public; a non-owner read returns `404`.

## 5. Requirements catalogue (business level)

Functional requirement IDs are owned per feature (`FR-1xx` platform, `FR-3xx` identity, `FR-4xx` RBAC,
`FR-5xx` listings, `FR-6xx` catalog, `FR-7xx` auctions, `FR-8xx` orders and ratings, `FR-9xx` inquiries,
`FR-10xx` moderation, `FR-11xx` banners, `FR-12xx` telemetry, `FR-13xx` privacy, `FR-14xx` comments).
Detailed statements live in the feature files; the source-to-requirement traceability is in §8, and
`specifications/traceability.md` maps every acceptance criterion to its primary FR/RULE/NFR and TEST.

## 6. Non-functional requirements

| ID | Requirement | Measure / verification |
|---|---|---|
| NFR-001 | GDPR-compliant personal data handling: lawful basis, consent records, data-subject rights, minimization, retention, encryption in transit, pseudonymization on erasure | Privacy feature acceptance tests; data inventory in `database.md` §7 |
| NFR-002 | Performance: read APIs p95 ≤ 300 ms at 50 000 listings; catalog search p95 ≤ 500 ms; write APIs p95 ≤ 500 ms; first contentful paint of catalog ≤ 2.5 s on a 4G profile | **Approved as a non-gated design target (POC, 2026-12-11).** No performance check is part of `marketplace-v2-baseline-4`; no acceptance criterion claims compliance. A `perf` gate is a future change request |
| NFR-003 | Human-readable code: intention-revealing names, small units, no comment restating code | Code review checklist in `coding-standards.md`; enforced by review |
| NFR-004 | DRY: shared behaviour in one place, no copy-paste logic across modules | Review checklist; duplicate-code static check |
| NFR-005 | Composition over deep inheritance: interfaces + delegation; interface-based dependency injection with an explicit lifetime (singleton for stateless adapters, per-request for request-scoped collaborators); no entity or controller inheritance hierarchies | ArchUnit rule: no class deeper than 2 levels below `Object` in domain packages; constructor injection review; scope declared on each bean |
| NFR-006 | Result pattern for predictable failures; exceptions reserved for programming/infrastructure faults | ArchUnit/unit tests assert no thrown business exception; API error catalog |
| NFR-007 | Quality gates: backend build, unit+integration tests, static analysis, ≥80 % line coverage on `domain` and `application` packages; frontend lint, typecheck, unit tests | Plan checks per feature |
| NFR-008 | Observability: structured JSON logs with correlation id, Prometheus metrics, a simple Grafana overview dashboard, and an immutable audit log for privileged actions; raw metrics retained 15 days, aggregated business metrics 24 months | Telemetry feature acceptance tests; dashboard and retention check |
| NFR-009 | Accessibility WCAG 2.2 AA for all public and authenticated pages (semantic HTML, labels, focus order, contrast, alt text, keyboard, reflow, touch targets) | Automated axe checks in frontend tests; manual checklist; per-feature UX acceptance criteria and independent visual review |
| NFR-010 | Deployability: container images, environment-based configuration, no secrets in the repository, reproducible local stack started with one compose command | Compose file + config tests |
| NFR-011 | Recoverability: daily database backup, RPO ≤ 24 h, RTO ≤ 4 h | **Deferred — out of POC scope.** The Product Owner confirmed a development POC run locally (Q-009); the compose stack documents a `pg_dump` command but no restore drill is gated |
| NFR-012 | Data integrity: all monetary values stored as integer minor units; all timestamps UTC | Schema constraints + serialization tests |
| NFR-013 | Abuse resistance: rate limits on authentication, bidding, messaging and reporting; upload size/type limits | Feature tests with 429 responses |
| NFR-014 | Dependency security: every backend and frontend dependency is checked for known vulnerabilities before implementation and in CI; a high/critical finding fails the build | `backend-deps` (OWASP dependency-check) and `frontend-deps` (`npm audit --audit-level=high`) plan checks |
| NFR-015 | Code-first domain model with controlled schema delivery: JPA entities model the domain; Flyway migrations are the only schema mechanism; automatic DDL generation is disabled in shared environments | Configuration test asserts `ddl-auto=validate`; Flyway migration test |
| NFR-016 | Real-time auction events: open auctions publish bid and close events to connected clients; clients fall back to polling when events are unavailable | FEAT-007 SSE test and browser scenario; polling fallback test |
| NFR-017 | Local media storage: uploaded images are stored on the application's filesystem with the relative path recorded in the database; no external object-storage service is required | Storage adapter test; compose volume test; path traversal test |
| NFR-018 | Theme support: light and dark mode with the same information and contrast requirements | Design-token tests; axe checks in both themes; visual review |

## 7. Assumptions and decisions

Product Owner decisions Q-001…Q-033 are recorded in `specifications/decisions/open-questions.md`; the
2026-12-13 remediation decisions are in `specifications/decisions/remediation-decisions-2026-12-13.md`.
The approved assumptions are listed in `specifications/decisions/assumptions.md` (A-01 … A-18). The package
is a **candidate for approval**; `specifications/decisions/baseline-approval-3.md` records the previous
approved baseline, and no approval record exists yet for baseline-4.

## 8. Source coverage and traceability

| Source item (`SRC-1`) | Requirements | Features |
|---|---|---|
| "place their products on sale" | FR-501…FR-513, RULE-501…RULE-513 | FEAT-005 |
| "picture upload" | FR-506…FR-509, RULE-510…RULE-512 | FEAT-005 |
| "product description" | FR-501, RULE-501 | FEAT-005, FEAT-006 |
| "product price" | FR-502, RULE-502, RULE-601 | FEAT-005, FEAT-006 |
| "contact details" | FR-901…FR-905, RULE-902, RULE-906, FR-307 (profile + sharing consent) | FEAT-009, FEAT-006, FEAT-003 |
| "telemetry metrics" | FR-1201…FR-1207, RULE-1201…RULE-1205 | FEAT-012 |
| "login, logout, authentication and authorization" | FR-301…FR-313, FR-401…FR-407 | FEAT-003, FEAT-004 |
| "buyer can be anonymous or logged in" | FR-601…FR-604, FR-606…FR-607, RULE-602 | FEAT-006 (see Q-002) |
| "bidding system for products" | FR-701…FR-714, RULE-701…RULE-713 | FEAT-007 |
| "basic marketing web banner module" | FR-1101…FR-1107, RULE-1101…RULE-1107 | FEAT-011 |
| "RBAC … each user can be both the buyer and a seller" | FR-401…FR-407, RULE-401…RULE-405 | FEAT-004 |
| "mimics the monetary transactions (no payment API)" | FR-801…FR-813, RULE-801…RULE-811 | FEAT-008 |
| "personal data security in accordance of EU GDPR" | FR-1301…FR-1312, NFR-001, AC-162/AC-193…AC-195 | FEAT-013 |
| "performance" | NFR-002 | All (thresholds), FEAT-006, FEAT-007 |
| "human readable code", "DRY", "composition over deep inheritance", "interface based dependency injection with defined lifetime scopes", "Result pattern" | NFR-003…NFR-006 | All; `coding-standards.md` §2.3–2.4 |
| "modern JAVA / React TS / PostgreSQL" | ADR-001, ADR-002, ADR-008 | FEAT-001, FEAT-002 |

### SRC-2 coverage (current v2 brief)

| Source item (`SRC-2`) | Requirements | Features |
|---|---|---|
| "user registration, login and log out using secure session cookies" | FR-301…FR-313, RULE-305, ADR-004, A-17 | FEAT-003 |
| "EU GDPR and personal data protections standards" | FR-1301…FR-1312, NFR-001, AC-162/AC-193…AC-195 | FEAT-013 |
| "Product should have multiple images, title, description, price, rating"; "thumbnails, opened full size only on click" | FR-505, FR-601…FR-604, FR-606…FR-609, FR-811/FR-812, RULE-510, RULE-810/811, AC-068/AC-152 | FEAT-005, FEAT-006, FEAT-008 |
| "Auction … bids of all users, show user aliases not e-mail" | FR-714, FR-701…FR-713, RULE-605, RULE-709 | FEAT-007 |
| "seller contact data visible, direct messaging … or if the seller approves phone/email" | FR-307/FR-312, FR-901…FR-908, RULE-902/906 | FEAT-003, FEAT-006, FEAT-009 |
| "Search products by category, name (title), date posted, price range" | FR-602/FR-603, RULE-604 | FEAT-006 |
| "RBAC with admin, moderator, seller roles" / "to be a seller user has to be registered" | FR-401…FR-407, RULE-401/402/513, AC-029/AC-030 | FEAT-003, FEAT-004, FEAT-005 |
| "Telemetry and logging (personal and sensitive data should not be logged)" | FR-1201…FR-1207, RULE-1201…RULE-1205 | FEAT-012 |
| "Marketing module allowing banners … date range or total clicks" | FR-1101…FR-1107, RULE-1103/1105/1107 | FEAT-011 |
| "Frontend responsive, modern … good UX practices" / "Errors should be user friendly" | NFR-009, NFR-018, UX artifacts | FEAT-002…FEAT-014 |
| "Don't implement email integration" / "Don't implement SEPA API integration" | EXC-01, EXC-04 | FEAT-008, FEAT-013 |
| "Moderators should be able to ban users and delete comments" | FR-1001…FR-1009, FR-1401…FR-1409 | FEAT-010, FEAT-014 |
| "Admins appoint moderators and have full access (can't change products)" | FR-401…FR-407, RULE-402/506 | FEAT-004, FEAT-005 |
| "Auctions have a time limit and a ticker on the frontend" | FR-503, FR-714, FR-713 | FEAT-005, FEAT-007 |
| "Live bids should be handled in real time (events)" | FR-713, NFR-016, ADR-011 | FEAT-007 |
| "light and dark mode" | NFR-018, design tokens | FEAT-002…FEAT-014 |
| "Result pattern, predictable errors and validations" | NFR-006, RULE-104 | All |
| "GlobalExceptionHandler and RateLimiting" | RULE-101/106, ADR-003 | FEAT-001 |
| "Problem details standard" | RULE-101, ADR-003 | FEAT-001 |
| "Modular monolith design with SpringModulith" | ADR-001, FR-109 | FEAT-001 |
| "Every dependency should be checked for known vulnerability" | NFR-014, AC-019 | FEAT-001 |
| "Use modern ORMs and code first approach" | NFR-015, A-15 | FEAT-001, all |
| "Use DTO object, database model never sent to frontend" | ADR-003, coding standards §2.5 | All |
| "Images stored on the drive with the path in the database" | NFR-017, ADR-005, RULE-510/511 | FEAT-005, FEAT-011 |
| "Docker for deployment" | NFR-010, ADR-001 | FEAT-001 |

Items not stated by either source and therefore decided by this package are marked as assumptions or
open questions; they are never presented as source requirements.

## 9. Glossary

- **Listing** — a seller's offer for one product; either `FIXED_PRICE` or `AUCTION`.
- **Auction** — timed selling mode with ascending bids and an automatic close.
- **Reserve price** — minimum amount the seller accepts; bids below it cannot win.
- **Buy-now price** — optional instant-purchase price on an auction.
- **Minimum increment** — smallest allowed step above the current high bid.
- **Order** — a purchase obligation created by a buy-now action or an auction win.
- **Simulated payment** — an internal, deterministic payment step that always succeeds and writes ledger entries; no external provider.
- **Ledger entry** — immutable record of a debit or credit against an order account.
- **Inquiry** — a listing-scoped message thread between one buyer and the seller.
- **Report** — a user's abuse claim about a listing, reviewed by a moderator.
- **Moderation action** — hide/restore listing or suspend/unsuspend user, recorded immutably.
- **Banner** — an admin-managed promotional image shown in a defined slot for a time window.
- **Erasure (anonymization)** — irreversible removal of personal data while retaining pseudonymized business records.
- **Contact sharing** — the seller's explicit, revocable consent to publish their email and phone on their listings (RULE-906).
- **Grace period** — 30-day window after an erasure request during which the account can be restored.

## 10. Out-of-scope behaviours confirmed by the source

The brief requires *mimicked* monetary transactions, so no rule may depend on a real payment provider,
card data, or money leaving the system. Any implementation that introduces a real PSP contradicts
`SRC-1` and requires a change request.
