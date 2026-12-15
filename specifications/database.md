# Persistence design — PostgreSQL 16

- Baseline: `marketplace-v2-baseline-4` · Status: **APPROVED and FROZEN — revision r7** (2026-12-15 amendments: DB-007 `category` moved to FEAT-004/V003; DB-012 `auction` moved to FEAT-005/V004; r5 content otherwise unchanged)
- Author: Database Expert role pass. Inputs: `domain-model.md`, `business-rules.md`, `architecture.md`.
- Target DDL: `specifications/database/schema.sql` (declarative target, **not executed**).
- Migration order: `specifications/database/migrations.md`.
- No schema, migration or query in this document has been executed; nothing is claimed to be tested.

## 1. Storage decisions

- PostgreSQL 16, one database, one schema (`public`), Flyway forward-only migrations.
- Extensions: `citext` (case-insensitive email/category slug), `pgcrypto` (`gen_random_uuid()`).
- Identifiers: `uuid` primary keys, application-generated or DB default; `bigserial` for append-only
  high-volume logs.
- Enumerations: `text` + `CHECK` constraints instead of PostgreSQL enums, so adding a value is a
  non-blocking migration.
- Money: `amount_minor BIGINT` + `currency CHAR(3)` (`EUR`); never floating point (RULE-102).
- Time: `timestamptz` everywhere; the application writes UTC (RULE-103).
- Media: validated files are written to the local `MEDIA_ROOT` volume; the database stores only a
  server-generated **relative** path (`media_upload.storage_path`). No absolute path, user filename or
  binary content is stored in PostgreSQL (SRC-2, ADR-005).
- Concurrency: `version INTEGER` on mutable aggregates for optimistic locking; explicit row locks for
  bidding and auction close.
- Immutability: triggers reject `UPDATE`/`DELETE` on `audit_log`, `moderation_action` and
  `ledger_entry`, and reject amount changes on `bid`. `order_rating` is immutable after insert.

## 2. Entity/table inventory

| DB ID | Table | Owner feature | Purpose | Key constraints |
|---|---|---|---|---|
| DB-001 | `app_user` | FEAT-003 | Account, credentials, status, contact-sharing consent flag | `email citext UNIQUE`, status check, deleted ⇒ no PII |
| DB-002 | `user_role` | FEAT-003/004 | Additional roles | PK `(user_id, role)`, role in SELLER/MODERATOR/ADMIN |
| DB-003 | `refresh_token` | FEAT-003 | Refresh-token families | `token_hash UNIQUE`, family index |
| DB-004 | `consent_record` | FEAT-003/013 | Consent evidence for TERMS, PRIVACY, MARKETING, CONTACT_SHARING | type check, version, granted/revoked |
| DB-005 | `password_reset_token` | FEAT-003 | Reset tokens | `token_hash UNIQUE`, expiry |
| DB-006 | `login_attempt` | FEAT-003 | Lockout + abuse stats | index `(email_hash, attempted_at)` |
| DB-007 | `category` | FEAT-004 | Flat category list | `slug citext UNIQUE` |
| DB-008 | `listing` | FEAT-005 | Listing aggregate | sale-mode/price checks, FTS vector, status check |
| DB-009 | `listing_image` | FEAT-005 | Ordered images | one primary per listing, `(listing_id, position)` unique |
| DB-010 | `media_upload` | FEAT-005 | Staged local files | `storage_path UNIQUE` (relative), status check, owner |
| DB-011 | `listing_revision` | FEAT-005 | Edit audit snapshot | `(listing_id, revision_no)` unique |
| DB-012 | `auction` | FEAT-005/007 | Auction terms and state; created with the listing, bidding lifecycle owned by FEAT-007 | price checks incl. buy-now ≥ reserve, `ends_at > starts_at` |
| DB-013 | `bid` | FEAT-007 | Bids | `(listing_id, amount_minor)` unique, immutable amount |
| DB-014 | `marketplace_order` | FEAT-008 | Orders | partial unique active order per listing, `buyer_id <> seller_id`, `total = item + fee` |
| DB-015 | `payment` | FEAT-008 | Simulated captures | one `CAPTURED` per order (partial unique) |
| DB-016 | `ledger_entry` | FEAT-008 | Append-only money movement | `(order_id, account, direction)` unique, immutable |
| DB-017 | `inquiry_thread` | FEAT-009 | Buyer–seller threads | `(listing_id, buyer_id)` unique |
| DB-018 | `inquiry_message` | FEAT-009 | Messages | body length check, soft-delete columns, body retained on erasure, partial thread index |
| DB-019 | `report` | FEAT-010 | Abuse reports | one OPEN per `(listing_id, reporter_id)` |
| DB-020 | `moderation_action` | FEAT-010/014 | Moderation decisions | immutable, target/action checks incl. `DELETE_COMMENT` and `RESOLVE_REPORT` with `REPORT` target |
| DB-021 | `audit_log` | FEAT-010/012 | Immutable privileged-action log | append-only trigger, target/actor indexes |
| DB-022 | `banner` | FEAT-011 | Promotional banners | window check, https target, slot check, optional `max_clicks` |
| DB-023 | `banner_daily_stat` | FEAT-011 | Daily impressions/clicks | PK `(banner_id, stat_date)` |
| DB-024 | `metric_daily` | FEAT-012 | Aggregated business metrics | PK `(metric_name, stat_date)` |
| DB-025 | `privacy_request` | FEAT-013 | Export/erasure requests | one REQUESTED per `(user_id, type)` |
| DB-026 | `idempotency_key` | FEAT-001 | Replay protection | PK `(user_id, key)` |
| DB-027 | `scheduled_job_run` | FEAT-012 | Job observability | job name + started_at index |
| DB-028 | `order_rating` | FEAT-008 | One 1–5 star rating per completed order | `order_id UNIQUE`, stars 1–5, immutable |
| DB-029 | `listing_comment` | FEAT-014 | Public listing comments | body length check, `edited_at`/`version`, soft delete, listing/author indexes |

Relationship summary: `app_user 1—N listing` (seller), `listing 1—N listing_image`,
`listing 1—1 auction`, `auction 1—N bid`, `listing 1—N marketplace_order` (at most one active order;
cancelled/expired orders remain historical), `order 1—N payment|ledger_entry`, `order 1—0..1 order_rating`,
`listing 1—N inquiry_thread`, `thread 1—N inquiry_message`, `listing 1—N report`,
`listing 1—N listing_comment`, `banner 1—N banner_daily_stat`.

## 3. Business invariants and where they are enforced

| Invariant | DB enforcement | Application enforcement |
|---|---|---|
| INV-01 one active order per listing | partial unique index on `marketplace_order (listing_id)` for `AWAITING_PAYMENT`, `PAID`, `COMPLETED` | transaction + `MARKETPLACE_ALREADY_SOLD`; cancelled/expired orders release the listing for resale |
| INV-02 one winner per auction | `auction.current_high_bid_id` FK + guarded status update | close transaction with row lock |
| INV-03 money conserved per order | unique `(order_id, account, direction)`; no sum constraint possible | ledger writer + reconciliation query in tests |
| INV-04 hidden listing accepts no trade | none (stateful) | `SELECT … FOR UPDATE` on listing/auction, status check |
| INV-05 no self-transaction | `CHECK (buyer_id <> seller_id)` on order | bid/buy-now ownership check |
| INV-06 no PII in telemetry | none (shape) | PII deny-list test, serializers |
| INV-07 erasure keeps no PII | `CHECK (status <> 'DELETED' OR (email LIKE 'deleted+%@invalid' AND display_name = 'Deleted user' AND password_hash IS NULL AND phone_e164 IS NULL AND city IS NULL AND contact_sharing_enabled = false AND anonymized_at IS NOT NULL))` | anonymization job |
| INV-08 privileged actions immutable | immutability triggers | no update/delete paths in code |
| INV-10 one rating per completed order | `UNIQUE (order_id)` on `order_rating`; stars check | `COMPLETED` order check + `MARKETPLACE_DUPLICATE_RATING` |
| INV-11 seller role required to sell | `CHECK role IN ('SELLER','MODERATOR','ADMIN')`; `SELLER` row on registration | capability check in listing use cases |
| INV-12 deleted comments are hidden | partial index/predicate on `deleted_at IS NULL`; soft-delete columns | public queries filter deleted; moderation audit |

## 4. Index and access-pattern plan

| Access pattern | Index |
|---|---|
| Login by email | `app_user (email)` unique |
| Role lookup per request | `user_role (user_id)` |
| Refresh validation | `refresh_token (token_hash)` unique |
| Lockout check | `login_attempt (email_hash, attempted_at DESC)` |
| Catalog: active listings newest | `listing (status, created_at DESC, id DESC)` partial `WHERE status='ACTIVE'` |
| Catalog: by category | `listing (category_id, status, created_at DESC)` |
| Catalog: keyword search | GIN on `listing.search_vector` |
| Catalog: ending soon | `auction (status, ends_at ASC)` |
| Auction close claim | `auction (status, ends_at)` with `FOR UPDATE SKIP LOCKED` |
| Bid history | `bid (listing_id, placed_at DESC)`; unique `(listing_id, amount_minor)` |
| Seller workspace | `listing (seller_id, status, updated_at DESC)` |
| Order lists | `marketplace_order (buyer_id, created_at DESC)`, `(seller_id, created_at DESC)` |
| Order expiry job | `marketplace_order (status, payment_due_at)` |
| Inquiries | `inquiry_thread (buyer_id, last_message_at DESC)`, `(seller_id, last_message_at DESC)` |
| Moderation queue | `report (status, created_at ASC)` |
| Comment list | `listing_comment (listing_id, created_at ASC) WHERE deleted_at IS NULL` |
| Rating aggregate | `order_rating (listing_id)`; `UNIQUE (order_id)` |
| Audit lookup | `audit_log (target_type, target_id, created_at DESC)`, `(actor_id, created_at DESC)` |
| Banner serving | `banner (slot, active, starts_at, ends_at)` |
| Metrics dashboard | `metric_daily (stat_date, metric_name)` |
| Idempotency replay | `idempotency_key (user_id, key)` PK, `(created_at)` for cleanup |

## 5. Transactions and concurrency semantics

- **Bid**: `BEGIN` → `SELECT … FROM auction WHERE listing_id = ? FOR UPDATE` → validate state/amount →
  `INSERT bid` → `UPDATE previous bid SET status='OUTBID'` → `UPDATE auction SET current_high_bid_id,
  bid_count` → `COMMIT`. Concurrent duplicate amounts fail on the unique constraint, mapped to
  `MARKETPLACE_BID_OUTBID`.
- **Auction close**: claim due rows `FOR UPDATE SKIP LOCKED`; per row, guarded `UPDATE auction SET
  status=… WHERE status='OPEN'`; on winner, insert order in the same transaction; commit per batch.
- **Payment**: one transaction covers `payment` insert, order status transition (`WHERE status =
  'AWAITING_PAYMENT'`), listing `SOLD`, and ledger inserts.
- **Order expiry**: guarded transition `AWAITING_PAYMENT → EXPIRED`; idempotent under retry.
- **Rating**: read the order with `FOR UPDATE`, require `COMPLETED` and buyer = actor, insert one
  `order_rating`; the unique `order_id` constraint maps a duplicate to `MARKETPLACE_DUPLICATE_RATING`.
- **Comment**: validate listing state, insert `listing_comment`; edit updates `body`, increments `version` and
  sets `edited_at` under a `WHERE version = :expected` guard; soft delete updates `deleted_at` and
  `deleted_by`, and for moderator deletion writes the moderation action and audit row in the same
  transaction. Public queries filter `deleted_at IS NULL`.
- **Media**: stream the upload to a temporary file, validate, move atomically under `MEDIA_ROOT`, then
  commit the `media_upload` row. If the transaction fails, the temporary/staged file is removed.
- **SSE publication**: domain events are published after commit; event delivery is best-effort and never
  part of the business transaction (ADR-011).
- **Erasure**: anonymization in batches inside one transaction per user; orders are retained with the
  pseudonymous user id; comment author links are pseudonymized and comments soft-deleted; inquiry messages
  are soft-deleted without mutating their bodies (Q-030).
- Isolation level `READ COMMITTED` with explicit locks; no `SERIALIZABLE` requirement identified.

## 6. Migration plan (forward-only)

| Version | Feature | Content | Safety |
|---|---|---|---|
| `V001` | FEAT-001 | extensions, `idempotency_key`, `scheduled_job_run`, `audit_log` without actor/user foreign keys | additive |
| `V002` | FEAT-003 | `app_user`, `user_role`, `refresh_token`, `consent_record`, `password_reset_token`, `login_attempt`; adds deferred `audit_log.actor_id` and `idempotency_key.user_id` foreign keys | additive |
| `V003` | FEAT-004 | `category` (DB-007) and access-control indexes on `user_role` | additive |
| `V004` | FEAT-005 | `category` seed, `listing`, `auction` (DB-012), `media_upload` with `storage_path`, `listing_image`, `listing_revision` | additive |
| `V005` | FEAT-006 | `listing.search_vector` + GIN index + catalog indexes (incl. `published_at` for date filters) | additive, generated column rewrite on empty/small table |
| `V006` | FEAT-008 | `marketplace_order`, `payment`, `ledger_entry`, `order_rating`; partial unique active order per listing; immutable rating/ledger triggers | additive |
| `V007` | FEAT-007 | `bid`, `auction.current_high_bid_id` FK, bid immutability triggers, unique active bid; `auction` table already created by V004 | additive |
| `V008` | FEAT-009 | `inquiry_thread`, `inquiry_message` with soft-delete columns | additive |
| `V009` | FEAT-010 | `report`, `moderation_action` incl. `DELETE_COMMENT`, immutability triggers | additive |
| `V010` | FEAT-011 | `banner` incl. `max_clicks`, `banner_daily_stat` | additive |
| `V011` | FEAT-014 | `listing_comment` with body check, edit/version and soft-delete columns, listing/author indexes | additive |
| `V012` | FEAT-012 | `metric_daily`, job/audit indexes | additive |
| `V013` | FEAT-013 | `privacy_request`, anonymization support index, retention indexes; prerequisites V002, V004, V006, V008, V009, V011, V012 | additive |

Rules: no destructive statement without an ADR and explicit approval; a column removal is preceded by a
release that stops writing it; backfills run in bounded batches with a validation query; each migration
must be idempotent-safe under Flyway's transaction and must not lock a table for longer than 5 s on the
target volume (proposed, unmeasured).

## 7. Data lifecycle, retention and privacy mapping

| Data | Classification | Retention | Mechanism |
|---|---|---|---|
| `app_user.email`, `phone_e164`, `city`, `display_name`, `password_hash`, `contact_sharing_enabled` | personal / secret | until erasure + 30-day grace | email replaced with non-routable placeholder, display name set to `Deleted user`, other fields cleared, sharing flag reset (RULE-1303) |
| `consent_record` (incl. `CONTACT_SHARING`) | personal evidence | 6 years after withdrawal (Q-005) | retained, pseudonymized user link |
| `refresh_token`, `password_reset_token` | secret | 30 days after expiry | delete job |
| `login_attempt` | personal (hashed email/IP) | 90 days | delete job |
| `listing` content and `listing_image` | public / personal (seller link) | until archive + erasure | archived, images deleted |
| `media_upload.storage_path` and local files | personal (owner) / public when attached | until detach + 24 h, or erasure | file deleted, path removed; no orphan files |
| `bid` | personal (bidder link) | 6 years (financial relevance) | pseudonymized user link |
| `marketplace_order`, `payment`, `ledger_entry` | personal + financial | 6 years (Q-005) | pseudonymized user link, never deleted |
| `order_rating` | personal (buyer link) | while listing exists; buyer link pseudonymized on erasure | aggregate retained, buyer link pseudonymized |
| `inquiry_message` | personal | until erasure | soft-deleted on erasure; body retained but never returned (Q-030) |
| `listing_comment` | personal | minimum 24 months or until erasure | soft delete only; author display name pseudonymized; no automated hard delete in baseline-4 (Q-029) |
| `report` | personal | 24 months | pseudonymize reporter on erasure |
| `audit_log`, `moderation_action` | personal (actor) | 24 months | retained, actor id pseudonymized |
| `metric_daily`, `banner_daily_stat` | aggregate, non-personal | 24 months | delete job |
| `idempotency_key` | internal | 24 hours | delete job |
| Application logs | operational | 90 days | log rotation |

## 8. Backup, recovery and operations

- Daily `pg_dump` (custom format) plus a `media-data` volume archive and a documented restore drill are
  runbook guidance only. NFR-011 is deferred/out of POC scope; no restore drill is a release gate.
  RPO 24 h and RTO 4 h remain non-gated design targets.
- Point-in-time recovery is not configured in baseline-4 (single instance); documented as a limitation.
- Migrations are applied at startup by Flyway with a schema-history table; a failed migration stops the
  application and requires manual forward repair, never automatic rollback of applied versions.
- Reindex/vacuum defaults; the FTS index is rebuilt by `REINDEX` if corrupted.

## 9. Resolved data decisions

- Q-003 answered: simulated capture, no refunds or failure states; `payment` keeps only `CAPTURED`/`FAILED`.
- Q-005 answered: 6-year financial retention, 90-day logs, 24-month audit; retention values above are
  confirmed policy.
- Q-006/Q-015 answered: contact sharing is account-level (`app_user.contact_sharing_enabled`); no email or
  phone column is needed on `listing`. Per-listing control would add a nullable override later, additively.
