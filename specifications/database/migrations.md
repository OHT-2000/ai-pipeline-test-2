# Migration order and per-feature schema deltas

- Baseline: `marketplace-v2-baseline-4` · Status: **APPROVED and FROZEN — revision r7** (2026-12-15 amendments: DB-007 `category` moved to FEAT-004/V003; DB-012 `auction` moved to FEAT-005/V004)

Forward-only Flyway migrations. Each feature that changes schema owns exactly one migration file;
features with no schema change own none. A migration that has been applied is never modified. The target shape is `schema.sql`; migrations realize it incrementally.

| Order | File (proposed path) | Feature | Delta | Prerequisite |
|---|---|---|---|---|
| 1 | `backend/src/main/resources/db/migration/V001__platform_foundation.sql` | FEAT-001 | `citext`, `pgcrypto`, `reject_mutation()`, `idempotency_key`, `scheduled_job_run`, `audit_log`; actor/user foreign keys deferred | empty database |
| 2 | `V002__identity.sql` | FEAT-003 | `app_user`, `user_role` (SELLER/MODERATOR/ADMIN), `refresh_token`, `consent_record` (incl. `CONTACT_SHARING`), `password_reset_token`, `login_attempt`; adds `audit_log.actor_id` and `idempotency_key.user_id` foreign keys | V001 |
| 3 | `V003__access_control.sql` | FEAT-004 | `category` (DB-007), access-control indexes on `user_role` | V002 |
| 4 | `V004__selling.sql` | FEAT-005 | `category` seed, `listing`, `auction` (DB-012), `media_upload` with `storage_path`, `listing_image`, `listing_revision` | V003 |
| 5 | `V005__catalog_search.sql` | FEAT-006 | `listing.search_vector` generated column, GIN index, catalog partial indexes incl. `published_at` | V004 |
| 6 | `V006__orders_payments_ratings.sql` | FEAT-008 | `marketplace_order`, `payment`, `ledger_entry`, `order_rating`; partial unique active order per listing; append-only/immutability triggers | V004 |
| 7 | `V007__auction.sql` | FEAT-007 | `bid`, `auction.current_high_bid_id` FK, bid immutability triggers, unique active bid; `auction` table already created by V004 | V004, V006 |
| 8 | `V008__inquiries.sql` | FEAT-009 | `inquiry_thread`, `inquiry_message` with soft-delete columns; erasure never mutates `body` | V004 |
| 9 | `V009__moderation.sql` | FEAT-010 | `report`, `moderation_action` incl. `DELETE_COMMENT` and `RESOLVE_REPORT` with `REPORT` target, append-only triggers | V003, V004 |
| 10 | `V010__banners.sql` | FEAT-011 | `banner` incl. `max_clicks`, `banner_daily_stat` | V004 |
| 11 | `V011__comments.sql` | FEAT-014 | `listing_comment`, body check, edit/version and soft-delete columns, listing/author indexes | V004, V002 |
| 12 | `V012__telemetry.sql` | FEAT-012 | `metric_daily`, audit/job indexes | V001 |
| 13 | `V013__privacy.sql` | FEAT-013 | `privacy_request`, anonymization/retention indexes | V002, V004, V006, V008, V009, V011, V012 |

## Rules

1. Migrations are additive; no `DROP` or type change in baseline-4. A destructive change needs an ADR and
   Product Owner approval.
2. `V005` adds a generated column and index; safe on the empty baseline table, and must be re-evaluated
   (online rewrite) before production data exists.
3. Backfills (none required in baseline-4 beyond category seeding) must be bounded and idempotent.
4. Every migration is verified by a Testcontainers test that applies all migrations from an empty database
   and asserts `flyway_schema_history` contains all versions; re-running applies none.
5. If a migration fails in an environment, the application must not start; repair forward, never
   `flyway repair` blindly or delete applied history.
6. Data-preserving rollback: restore the last backup and re-apply forward migrations; there is no
   automatic down-migration.
