# Architecture baseline

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval** (baseline-4 revision: feature ownership, migration order, API authorization, NFR gating and Direction A
  design integration)
- Author: Solution Architect role pass. Inputs: `business-specification.md`, `business-rules.md`,
  `domain-model.md`, `SRC-1`, `SRC-2`.
- Decisions: `decisions/ADR-001-*.md` … `ADR-014-*.md`. Contracts: `contracts/api-v1.md`,
  `contracts/error-codes.md`.
- All repository paths below are **planned** (greenfield); nothing in `backend/` or `frontend/` exists yet.

## 1. System shape

A modular monolith: one Spring Boot application organised and verified with Spring Modulith, exposing a
versioned REST API and a Server-Sent Events (SSE) stream for auction updates. One React single-page
application is served as static files, one PostgreSQL database stores state, images are stored on the
application's local filesystem (Docker volume) with relative paths in the database, and a reverse proxy
terminates TLS and routes traffic.

```
            ┌──────────────────────────── Browser ────────────────────────────┐
            │  React SPA (Vite build, static assets)                          │
            └───────────────┬─────────────────────────────┬───────────────────┘
                            │ HTTPS (same origin)         │ SSE /api/v1/.../events
                    ┌───────▼────────┐                    │
                    │ Nginx (proxy)  │                    │
                    │ /  -> SPA      │                    │
                    │ /api -> app    │                    │
                    │ /media -> app  │                    │
                    └───────┬────────┘                    │
                            │ /api/v1                     │
                    ┌───────▼─────────────────────────────▼───────────────┐
                    │ Spring Boot + Spring Modulith (single jar)          │
                    │ api → application → domain                          │
                    │            infrastructure                           │
                    └───────┬───────────────────────┬─────────────────────┘
                            │ JDBC (pooled)         │ filesystem
                    ┌───────▼────────┐      ┌───────▼──────────────────┐
                    │ PostgreSQL 16  │      │ media-data volume        │
                    │ Flyway-managed │      │ listing/ and banner/     │
                    └────────────────┘      └──────────────────────────┘
                            │
                    ┌───────▼─────────────────────────────┐
                    │ Scheduler (same JVM)                │
                    │ auction close, expiry, retention,   │
                    │ anonymization, image GC             │
                    └─────────────────────────────────────┘
```

## 2. Technology stack (ADR-001, ADR-002, ADR-005, ADR-008, ADR-011, ADR-012, ADR-013)

| Layer | Choice | Version floor | Rationale |
|---|---|---|---|
| Language (backend) | Java | 21 (LTS) | Matches organisation standard; records, sealed types and pattern matching support the Result pattern |
| Framework | Spring Boot + Spring Modulith (Web, Security, Data JPA, Validation, Actuator) | 3.3.x / 1.2.x | Modular monolith with verified module boundaries (SRC-2) |
| Build | Maven (single module) | 3.9 | Simple, reproducible, one module keeps a vertical slice buildable |
| Database | PostgreSQL | 16 | Organisation standard; full-text search, `citext`, JSONB |
| Migrations | Flyway | 10.x | Versioned, ordered, reviewable SQL; JPA entities are code-first, Flyway is the only schema delivery (NFR-015) |
| Media storage | Local filesystem + Docker volume, relative path in DB | current | SRC-2 explicitly requires images on the drive with the path in the database |
| Real-time | Server-Sent Events (SSE) | current | SRC-2 live bids; simpler than WebSocket, one-way server push, polling fallback |
| Frontend | React + TypeScript + Vite | React 18, TS 5, Vite 5 | Organisation standard; fast dev loop |
| Frontend data | TanStack Query + React Router | 5.x / 6.x | Server-state cache and routing without bespoke plumbing |
| Frontend tests | Vitest + React Testing Library + MSW, axe-core | current | Unit/component/a11y checks |
| Backend tests | JUnit 5, AssertJ, Testcontainers (PostgreSQL), temporary media directory | current | Real infrastructure, no mocked repositories |
| Static analysis | SpotBugs + PMD + Checkstyle (backend), ESLint + Prettier + `tsc --noEmit` (frontend), ArchUnit, Spring Modulith verification | current | NFR-003…NFR-006, module boundaries |
| Dependency security | OWASP dependency-check (backend), `npm audit` (frontend) | current | NFR-014, SRC-2 |
| Observability | Micrometer + Prometheus + Grafana, structured JSON logs, `audit_log`; 15-day raw metric retention, 24-month aggregated business metrics | current | NFR-008, Q-014, ADR-013 |
| Packaging | Docker images + docker compose with `media-data`, `prometheus-data` and `grafana-data` volumes | current | NFR-010, SRC-2 Docker, Q-014 |

## 3. Backend structure

Package-by-feature, four layers per module (`com.marketplace.<module>`):

```
backend/src/main/java/com/marketplace/
  platform/        error model, Result, ProblemDetails mapping, correlation, security config, clock
  identity/        account, credentials, sessions, consent, profile
  access/          roles, role administration
  selling/         listings, images, categories, local media storage adapter
  catalog/         public read model and search
  trading/         auctions, bids, orders, payments, ledger, ratings, scheduler jobs, SSE publisher
  communication/   inquiries, messages
  community/       listing comments and comment moderation
  trust/           reports, moderation, audit
  marketing/       banners
  insight/         daily metrics, dashboard
  privacy/         export, erasure, retention
```

Per module: `api` (controllers, request/response DTOs, mappers), `application` (use cases,
transaction boundaries, returns `Result<T>`), `domain` (aggregates, value objects, invariants, repository
ports), `infrastructure` (JPA entities/adapters, storage, mail stub). Dependencies point inward only;
`api` and `infrastructure` never leak into `domain`. Cross-module calls go through published application
interfaces, never another module's repositories.

### 3.1 Error and Result model (ADR-003)

```java
public sealed interface Result<T> permits Result.Ok, Result.Err {
    record Ok<T>(T value) implements Result<T> {}
    record Err<T>(DomainError error) implements Result<T> {}
}
public record DomainError(String code, String message, HttpStatus status, List<FieldViolation> violations) {}
```
- Use cases return `Result<T>`; controllers translate `Err` to `problem+json` using the error catalogue.
- `@RestControllerAdvice` handles only: `DomainError` unwrapping (defensive), validation exceptions,
  `MethodArgumentTypeMismatch`, `AccessDeniedException`, and `Exception` → `MARKETPLACE_INTERNAL_ERROR`
  with a correlation id and no internal detail.
- Every error code is registered in `contracts/error-codes.md`; an unknown code fails a unit test.

### 3.2 Authentication and authorization (ADR-004)

- Login → short-lived access JWT (15 min, HS256, secret from environment) in the `Authorization: Bearer`
  header, plus an opaque refresh token in an `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth` cookie.
  The refresh cookie is the secure session cookie required by SRC-2; the access token is held in memory
  only and is never written to `localStorage`.
- Refresh rotates the token; reuse revokes the family (RULE-305).
- Roles are read from the database per request (60 s cache) so grants apply without re-login (RULE-401).
  Registration writes `SELLER`; only a `SELLER` may create or publish listings (RULE-401, RULE-511).
- Method security (`@PreAuthorize`) enforces capabilities; resource ownership is checked inside the use
  case with the resource loaded in the same transaction (RULE-403).
- Anonymous access is limited to `GET` catalog, listing detail, comments, banner, category and SSE
  endpoints (see `contracts/api-v1.md` §Public endpoints).

### 3.3 Transactions and concurrency

- One transaction per use case, opened in `application` (`@Transactional`), never in controllers.
- Bids: `SELECT … FOR UPDATE` on the `auction` row, then validate and insert; a unique constraint on
  `(listing_id, amount_minor)` is the last line of defence (RULE-709).
- Auction close, order expiry, retention and anonymization jobs claim work with
  `FOR UPDATE SKIP LOCKED` and guarded status transitions so each unit of work happens exactly once
  (RULE-710).
- Optimistic locking (`version`) on listings, auctions, orders and banners; stale writes →
  `MARKETPLACE_VERSION_CONFLICT`.
- Ratings: `UNIQUE (order_id)` on `order_rating`; the insert is guarded by a `COMPLETED` order read in the
  same transaction. Duplicate insert maps to `MARKETPLACE_DUPLICATE_RATING`.
- Comments: insert validates the listing state; author edit updates `body`, increments `version` and sets
  `edited_at` under a version guard; soft delete updates `deleted_at`/`deleted_by` and writes the
  moderation action and audit row in one transaction. Public queries always filter `deleted_at IS NULL`.
- SSE: events are published after the transaction commits (`@TransactionalEventListener(AFTER_COMMIT)`);
  a failed event publication never rolls back the bid or close transaction (RULE-713).

### 3.4 Scheduled work

Single active instance (EXC-09). Jobs run in the application process with a database-backed claim:

| Job | Interval | Rule |
|---|---|---|
| Close due auctions | 30 s | RULE-706, RULE-710 |
| Expire unpaid orders | 60 s | RULE-803 |
| Auto-complete paid orders | 1 h | RULE-807 |
| Aggregate daily metrics flush | 5 min | RULE-1202 |
| Retention and anonymization | daily 03:00 UTC | RULE-1204, RULE-1303 |
| Image garbage collection | daily 04:00 UTC | RULE-512 |

Jobs are disabled in tests unless explicitly enabled, and expose a Micrometer counter and a
`job_runs` audit line.

## 4. Trust boundaries and security controls

| Boundary | Control |
|---|---|
| Browser ↔ Nginx | TLS only; HSTS; CSP without `unsafe-inline`; `X-Content-Type-Options`, `Referrer-Policy` |
| Browser ↔ API | Bearer JWT for access; refresh cookie scoped to `/api/v1/auth`; CSRF protection on refresh/logout via `SameSite=Lax` + origin check |
| API ↔ PostgreSQL | Private network, least-privilege role, no dynamic SQL concatenation |
| API ↔ local media | Server-generated relative paths, no user filenames, path-traversal rejection, media served through the app or a static path with no directory listing |
| Uploaded content | Type/size/magic-byte validation, image re-encode optional, no SVG, no HTML serving |
| SSE stream | Anonymous read of public auction state only; no personal data; connection limits per IP; heartbeat and disconnect on close |
| Admin surfaces | Role-gated, audited, no anonymous access, rate limited |
| Logs/metrics | PII deny-list, no tokens, no message bodies (RULE-1201) |

Data classification: public (listings, banners, comments, rating aggregates), internal (orders, bids),
personal (email, phone, name, messages, comment author, rating buyer link), secret (password hash, refresh
tokens, JWT secret). Personal and secret data never leave the API except to their owner, the counterparty
after payment, an audited admin, or — for the seller's email and phone only — a public listing reader when
the seller explicitly enabled contact sharing (RULE-906). Inquiry and comment endpoints never expose
contact details.

## 5. Failure behaviour

| Failure | Behaviour |
|---|---|
| Database unavailable | API returns `503 MARKETPLACE_DEPENDENCY_UNAVAILABLE` with `Retry-After`; readiness probe fails |
| Local media directory unavailable or full | Upload and attach fail with `503`; existing images continue to serve from the volume; no partial DB rows |
| Scheduler missed run | Next run claims all due work; closing/expiry are idempotent, no double orders |
| Duplicate client retry | `Idempotency-Key` replays the stored response (RULE-105) |
| Partial payment write | Single transaction covers order state, payment row and ledger entries; all or nothing |
| Token theft/reuse | Refresh family revoked, user must re-authenticate |
| Oversized or malformed upload | Rejected before storage write; no orphan files |
| SSE connection lost | Client falls back to polling; the REST snapshot is authoritative |

No retry loops against external services exist in baseline-4 because no external payment provider is
integrated.

## 6. Performance and capacity assumptions

- Target workload: 50 000 listings, 500 000 bids, 100 000 orders; 50 req/s peak reads, 10 req/s peak
  writes (proposed, not measured).
- Catalog reads served by indexed queries and a `tsvector` GIN index; listing detail cached per request
  only (no application cache in baseline-4).
- Pagination bounded at 100 rows; no unbounded list endpoints.
- NFR-002 thresholds are non-gated design targets for the POC. No `perf` check is part of baseline-4;
  no acceptance criterion claims compliance.

## 7. Feature architecture constraints

| Feature | Components touched | Contract | Notes |
|---|---|---|---|
| FEAT-001 | `platform`, `infrastructure`, build, compose | error codes, health | Result, problem+json, Flyway, Spring Modulith verification, dependency checks, Testcontainers base, media volume |
| FEAT-002 | frontend shell + design system | `api-v1.md` §Public, §Auth | UI foundation, tokens, routing, API client, light/dark, error mapping |
| FEAT-003 | `identity` | `/auth/*`, `/me` | refresh rotation, lockout, consent, `SELLER` grant at registration |
| FEAT-004 | `access` | `/admin/users/*`, `/admin/categories`, `/admin` | role cache invalidation on grant/revoke; category administration; admin overview; `SELLER` is not admin-managed |
| FEAT-005 | `selling` + local media adapter | `/listings`, `/media/*` | multipart local upload, publish prerequisites |
| FEAT-006 | `catalog` (base read model) | `/catalog/*` | anonymous read, date-posted filter, base listing detail; auction/rating/comment panels added by later features |
| FEAT-007 | `trading` (auction, bid) + scheduler + SSE | `/listings/{id}/bids`, `/catalog/listings/{id}/events` | row lock, unique amount, real-time events with polling fallback |
| FEAT-008 | `trading` (order, payment, ledger, rating) | `/orders/*` | idempotent capture, ledger balance, one rating per completed order |
| FEAT-009 | `communication` | `/inquiries/*` | participant-only access, no contact details |
| FEAT-010 | `trust` | `/reports`, `/moderation/*` | immutable audit, conflict-of-interest, comment deletion action |
| FEAT-011 | `marketing` | `/admin/banners`, `/banners` | slot resolution, date window, click cap, daily counters, local images |
| FEAT-012 | `insight`, actuator, logging | `/admin/metrics`, `/actuator/prometheus` | PII deny-list, dashboard, audit query |
| FEAT-013 | `privacy` + scheduler | `/me/privacy/*`, `/admin/privacy/requests` | export artifact, anonymization, retention, comments/ratings handling, admin metadata list |
| FEAT-014 | `community` + `trust` | `/listings/{id}/comments`, `/moderation/comments/*` | public comments, author edit/delete, moderator soft delete with audit |

## 8. Deployment

- **Deployment target is a local development POC** (Q-009): the code is pulled into a developer machine and
  started with `docker compose up`. There is no production environment, no HA, no managed TLS termination
  and no backup schedule in baseline-4; NFR-011 is deferred accordingly.
- `infra/docker-compose.yml`: `postgres`, `backend`, `frontend` (Nginx), `prometheus`, `grafana`, and
  named `media-data`, `prometheus-data` and `grafana-data` volumes; the media volume is mounted into the
  backend at `/data/media`.
- Backend configuration exclusively from environment variables: `DB_URL`, `DB_USER`, `DB_PASSWORD`,
  `JWT_SECRET`, `MEDIA_ROOT` (default `/data/media`), `APP_BASE_URL`, `MAIL_MODE=log`, `COOKIE_SECURE`
  (default `true`, `false` allowed only in the `local` profile).
- Health: `/actuator/health` (liveness+readiness) and `/api/v1/health` (public minimal status).
- Observability: Prometheus scrapes `/actuator/prometheus` every 15 s and retains raw metrics for 15 days;
  Grafana provides one simple Marketplace overview dashboard. No alerting, log aggregation or hosted APM.
  Aggregated business metrics remain in `metric_daily` for 24 months (ADR-013).
- Startup order: Flyway migration → readiness. No destructive migration on startup without review.
- Backups: daily `pg_dump` plus a media-volume archive are runbook guidance only; NFR-011 is deferred and
  no restore drill is a release gate
  delivered with FEAT-001.
- Dependency security: backend OWASP dependency-check and frontend `npm audit` run as plan checks; a
  high/critical finding fails the build (NFR-014, ADR-012).

## 9. Known architecture risks

| Risk | Impact | Mitigation |
|---|---|---|
| Single-instance scheduler | Auction close delay during downtime | 30 s interval + catch-up claim on restart; documented in ADR-006 |
| Local media volume loss | Images lost while DB paths remain | Volume backup with the database; missing-file handling returns a placeholder and logs an alert |
| Path traversal / unsafe filenames | Unauthorized file read | Server-generated relative paths, normalized root, no user filenames (ADR-005) |
| SSE connection exhaustion | Memory/connection pressure | Per-IP connection cap, heartbeat, disconnect on close, polling fallback (ADR-011) |
| Post-moderation | Prohibited content briefly public | Report path, fast takedown, comment deletion, audit (Q-004) |
| Simulated payments | No real funds; ledger is illustrative | Explicit exclusion EXC-01, UI labelling "simulated" |
| Dependency vulnerability | Known CVE shipped | OWASP dependency-check + `npm audit` gate (NFR-014, ADR-012) |
| Seller contact details exposed after consent is withdrawn | Privacy complaint | 60 s maximum projection cache; consent revocation audited; RULE-906 tested (AC-067) |
| Local POC without TLS | Session cookie exposure on a shared network | `COOKIE_SECURE` stays `true` by default; the local override is documented as POC-only |
