# Migration order and per-feature schema deltas

Forward-only Flyway migrations. Each feature owns exactly one migration file and must not modify a
migration that has been applied. The target shape is `schema.sql`; migrations realize it incrementally.

| Order | File (proposed path) | Feature | Delta | Prerequisite |
|---|---|---|---|---|
| 1 | `backend/src/main/resources/db/migration/V001__platform_foundation.sql` | FEAT-001 | `citext`, `pgcrypto`, `reject_mutation()`, `idempotency_key`, `scheduled_job_run`, `audit_log` | empty database |
| 2 | `V002__identity.sql` | FEAT-003 | `app_user` (incl. `contact_sharing_enabled`, `contact_sharing_updated_at`), `refresh_token`, `consent_record` (incl. `CONTACT_SHARING`), `password_reset_token`, `login_attempt` | V001 |
| 3 | `V003__access_control.sql` | FEAT-004 | `user_role` (SELLER/MODERATOR/ADMIN) | V002 |
| 4 | `V004__selling.sql` | FEAT-005 | `category` + seed, `listing`, `media_upload` with `storage_path`, `listing_image`, `listing_revision` | V002 |
| 5 | `V005__catalog_search.sql` | FEAT-006 | `listing.search_vector` generated column, GIN index, catalog partial indexes incl. `published_at` | V004 |
| 6 | `V006__auction.sql` | FEAT-007 | `auction`, `bid`, `auction.current_high_bid_id` FK, bid immutability triggers, unique active bid | V004 |
| 7 | `V007__orders_payments.sql` | FEAT-008 | `marketplace_order`, `payment`, `ledger_entry`, append-only ledger triggers | V006 |
| 8 | `V008__inquiries.sql` | FEAT-009 | `inquiry_thread`, `inquiry_message` | V004 |
| 9 | `V009__moderation.sql` | FEAT-010/014 | `report`, `moderation_action` incl. `DELETE_COMMENT`, append-only triggers | V003, V004 |
| 10 | `V010__banners.sql` | FEAT-011 | `banner` incl. `max_clicks`, `banner_daily_stat` | V004 |
| 11 | `V011__telemetry.sql` | FEAT-012 | `metric_daily`, audit/job indexes | V001 |
| 12 | `V012__privacy.sql` | FEAT-013 | `privacy_request`, anonymization/retention indexes | V002, V007 |
| 13 | `V013__ratings.sql` | FEAT-008 | `order_rating`, unique order, stars check, immutability triggers | V007 |
| 14 | `V014__comments.sql` | FEAT-014 | `listing_comment`, body check, soft-delete columns, listing/author indexes | V004, V002 |

## Rules

1. Migrations are additive; no `DROP` or type change in baseline 1. A destructive change needs an ADR and
   Product Owner approval.
2. `V005` adds a generated column and index; safe on the empty baseline table, and must be re-evaluated
   (online rewrite) before production data exists.
3. Backfills (none required in baseline 1 beyond category seeding) must be bounded and idempotent.
4. Every migration is verified by a Testcontainers test that applies all migrations from an empty database
   and asserts `flyway_schema_history` contains all versions; re-running applies none.
5. If a migration fails in an environment, the application must not start; repair forward, never
   `flyway repair` blindly or delete applied history.
6. Data-preserving rollback: restore the last backup and re-apply forward migrations; there is no
   automatic down-migration.
