# ADR-006 — Auction close and expiry through a DB-claimed in-process scheduler

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: RULE-706, RULE-709, RULE-710, RULE-803, RULE-807

## Context
Auctions must close deterministically at `ends_at` and produce at most one order. The MVP excludes
high-availability clustering (EXC-09), but restarts and slow runs must not double-close or lose closes.

## Decision
- Spring `@Scheduled` job every 30 s selects due auctions with `SELECT … FOR UPDATE SKIP LOCKED` ordered by
  `ends_at`, transitions `OPEN → CLOSED_SOLD|CLOSED_UNSOLD` in the same transaction that creates the
  order, and commits per auction.
- Status transitions are guarded (`WHERE status = 'OPEN'`), making the operation idempotent under retry.
- Bid placement locks the same auction row, so a bid can never be accepted after the close transaction has
  claimed the row; a bid arriving after `ends_at` is rejected by RULE-704 even if the job is late.
- Expiry of unpaid orders and auto-completion use the same claim pattern.
- After a bid or close transaction commits, the trading module publishes a domain event; the SSE adapter
  (ADR-011) pushes `bid`/`closed` events to subscribers. Publication is after commit and best-effort; a
  failed publication never rolls back the business transaction.

## Alternatives considered
- Message broker with delayed messages: rejected — new infrastructure for a single-instance MVP.
- Database `pg_cron`: viable but couples business logic into SQL and complicates local development.
- Closing lazily on read: rejected — hidden side effects on GET requests, no order without traffic.

## Consequences
- Close latency ≤ 30 s + job duration; documented to users as "closing shortly after the end time".
- A single active instance is required; two instances would still be safe due to row locks but produce
  duplicate job noise.
- Tests must exercise concurrent close and bid paths with real PostgreSQL (Testcontainers).
