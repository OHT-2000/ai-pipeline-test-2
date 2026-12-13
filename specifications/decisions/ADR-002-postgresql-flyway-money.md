# ADR-002 — PostgreSQL 16, Flyway migrations, integer minor-unit money

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "PostreSQL for data persistence"; RULE-102, RULE-103, NFR-012

## Context
Money must never be represented as binary floating point. The model needs case-insensitive email
uniqueness, full-text search, JSONB audit metadata, and ordered, reviewable schema evolution.

## Decision
- PostgreSQL 16 with `citext`, `pgcrypto` and full-text search.
- Flyway owns the schema; every feature adds forward-only, additive migrations `V<nnn>__*.sql`.
- Money: `amount_minor BIGINT` + `currency CHAR(3)` fixed `EUR`, with `CHECK (amount_minor >= 0)` on
  price/bid columns; JSON exposes `amountMinor` and `currency`.
- Identifiers: UUID (`gen_random_uuid()`), plus `created_at timestamptz` for stable ordering.
- Optimistic locking via `version INTEGER` on mutable aggregates.

## Alternatives considered
- `NUMERIC(12,2)`: correct but invites scale drift and rounding decisions in code; minor units are
  unambiguous across Java and TypeScript.
- Hibernate `ddl-auto=update`: rejected — unreviewable, unsafe, cannot express constraints or indexes.
- Snowflake/sequence ids: unnecessary for a single database.

## Consequences
- Application code converts to `Money` at the boundary; a shared `Money` type prevents mixed units.
- Destructive migrations require an explicit reviewed step and a forward-recovery plan.
- `citext` must be installed by a migration with sufficient privileges.
