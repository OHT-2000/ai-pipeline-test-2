# FEAT-012 — Telemetry, metrics and audit observability

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-005 and Q-008 answered 2026-12-11; Q-014 answered 2026-12-13:
  Prometheus + Grafana overview dashboard, 15-day raw metrics, 24-month aggregated business metrics)
- Business owner / source references: SRC-1 "telemetry metrics", "personal data security in accordance of
  EU GDPR guidelines"; SRC-2 observability; Q-005, Q-014
- Depends on (FEAT IDs): FEAT-001, FEAT-004, FEAT-002, FEAT-014, FEAT-008, FEAT-003, FEAT-005, FEAT-007, FEAT-010, FEAT-011
- Requirement / RULE / NFR IDs: FR-1201…FR-1207, RULE-1201…RULE-1205, NFR-008, ADR-010, DB-024, DB-027

## 1. Business objective and boundaries (BA)
Operators need to see whether the platform is healthy and whether the business is working (registrations,
published listings, accepted bids, paid orders, comments, ratings, banner performance) without collecting personal data. Support
needs an audit trail for privileged actions.

Actors: operator (technical metrics, outside the product UI), admin (business dashboard and audit query).
In scope: Micrometer metrics, Prometheus endpoint, structured request logging with correlation id, business
metric recording and daily aggregation, admin metrics API, admin audit query, PII deny-list enforcement,
job run observability.
Exclusions: per-user analytics, funnels, third-party analytics SDKs, distributed tracing backend, alerting
rules, dashboards as code, log shipping configuration.

## 2. Functional requirements and workflows (BA)
- **FR-1201** The application exposes Prometheus-format metrics including HTTP request duration and status
  counters.
- **FR-1202** Every request logs one structured line with correlation id, route template, status and
  duration; request bodies, emails, tokens and IPs are never logged.
- **FR-1203** Domain events (registration, listing published, bid accepted, order paid, comment posted,
  rating submitted, banner impression, banner click) increment daily business counters.
- **FR-1204** An admin reads aggregated business metrics for a date range.
- **FR-1205** An admin queries the audit log by target or actor, paginated.
- **FR-1206** Scheduled jobs record claimed and failed counts per run.
- **FR-1207** The metrics response includes product ratings (count and average per day) and comment counts,
  aggregated without author identity.

Flows: event occurs → counter upsert for the UTC day → dashboard reads series. Failure: metrics backend
unavailable → counters still recorded in the database; log line cannot be written → request still succeeds.

## 3. Business rules and edge cases (BA)
RULE-1201 (no PII), RULE-1202 (aggregation), RULE-1203 (dashboard access), RULE-1204 (retention),
RULE-1205 (correlation).

Edge cases: a counter increment for the same event retried must not double-count when the event is
idempotent (use the same transaction as the event); the dashboard for a range with no data returns empty
points, not an error; `from` after `to` → `400`; metric names are a closed set validated by a test; audit
entries are read-only; `/actuator/prometheus` is not exposed through the public proxy.

## 4. Acceptance criteria (BA)
- **AC-130** `GET /api/v1/admin/metrics` returns `403 MARKETPLACE_FORBIDDEN` for a `USER` and a `MODERATOR`,
  and `200` for an `ADMIN`.
- **AC-131** A successful registration, listing publication, accepted bid, paid order, comment post and
  rating each increase their daily business counter by exactly one for the current UTC day; replaying an
  idempotent request does not increase any counter again.
- **AC-132** The admin metrics response contains only metric names, dates and integer values — no user id,
  email, display name or listing content.
- **AC-133** A test that emits a log line containing an email, a bearer token or a message body fails the PII
  deny-list check, and normal request logging includes correlation id, route template, status and duration.
- **AC-134** `/actuator/prometheus` returns HTTP metrics including `http_server_requests_seconds`, and the
  public proxy configuration does not route `/actuator/**` to the backend.
- **AC-135** Each scheduled job run writes one `scheduled_job_run` row with `claimed_count`, `failed_count`
  and a terminal status; an `ADMIN` can query the audit log filtered by target and by actor, and a
  `MODERATOR` receives `403 MARKETPLACE_FORBIDDEN` from `/admin/audit` (FR-1205).
- **AC-138** The metrics response includes daily comment count and rating count/average with no author or
  rater identity, and the metric-name test rejects an unregistered metric name.
- **AC-191** A banner impression and a banner click each increment their daily business counter exactly
  once per request; replaying an idempotent business event does not double count (FR-1203).
- **AC-192** The admin metrics response and Grafana overview include banner impressions/clicks, comment
  count, rating count/average and scheduled-job failures; Prometheus raw-metric retention is 15 days and no
  series contains a user id, email or token (FR-1204/FR-1206/FR-1207).
- **AC-225** The Compose configuration starts Prometheus and Grafana; Grafana provisioning includes the
  Marketplace overview dashboard; Prometheus is configured with 15-day retention; the public proxy does not
  route `/actuator/**`; a configuration check fails when any of these assets is missing (NFR-008, ADR-013).

- **AC-136** The admin metrics dashboard and audit query render at 1280x800 and 360x800 with a date-range control, metric series, empty and loading states, and a paginated audit table that collapses to cards on mobile; no personal data is rendered; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-137** A 403 shows the no-access state, a 400 invalid range shows a field-level error, a 5xx or 503 shows a safe retry banner with the correlation id, and a successful query announces the updated range; no chart relies on colour alone.

## 5. Architecture and interface contracts (Architect)
Components: `insight.api` (`AdminMetricsController`, `AdminAuditController`), `insight.application`
(`RecordMetric`, `FlushDailyMetrics`, `QueryMetrics`, `QueryAudit`), `platform.observability`
(`MetricRecorder`, `CorrelationFilter`, log encoder, PII deny-list), actuator configuration.
Contracts: `contracts/api-v1.md` §13. Trust boundary: metrics and audit are admin-only; Prometheus is
network-restricted. Failure behaviour: telemetry must never fail a business request; exceptions in
recording are caught and logged without payloads. Prometheus and Grafana run as local compose services
with the overview dashboard and retention in ADR-013. ADR-010, ADR-013.

## 6. Persistence and migration (Database Expert)
`V012__telemetry.sql`: `metric_daily` (DB-024, PK name/date), audit and job indexes (DB-021, DB-027).
Counter write uses `INSERT … ON CONFLICT (metric_name, stat_date) DO UPDATE SET value = value + 1` in the
event's transaction. Retention per RULE-1204, configurable, executed by FEAT-013's job. No backfill.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/insight/**`,
`backend/src/main/java/com/marketplace/platform/observability/**`,
`backend/src/main/resources/{logback-spring.xml,application.yml}`,
`backend/src/main/resources/db/migration/V012__telemetry.sql`,
`infra/prometheus/prometheus.yml`,
`infra/grafana/provisioning/dashboards/marketplace-overview.json`,
`frontend/src/features/admin-metrics/{MetricsDashboardPage.tsx,AuditLogPage.tsx}`.
Steps: `MetricRecorder` port with database and Micrometer adapters; call sites in identity, selling,
trading, marketing; correlation filter and JSON encoder; PII deny-list test; admin controllers; dashboard
with date range and simple line/table rendering; tests tagged `feature-012`.
Discretion: metric naming constants, chart library, sampling of technical metrics.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1201 | AC-130 | metrics endpoint per role | 403/403/200 |
| TEST-1202 | AC-131 | trigger events, replay | +1 each, no double count |
| TEST-1203 | AC-132 | metrics payload | aggregates only |
| TEST-1204 | AC-133 | PII log emission | deny-list test fails as designed |
| TEST-1205 | AC-134 | prometheus endpoint, proxy config | metrics present, not proxied |
| TEST-1206 | AC-135 | job run, audit query as ADMIN/MODERATOR | job row, filtered results; 403 for moderator |
| TEST-1207 | AC-138 | comment/rating metrics | counts/average, no identity |
| TEST-1208 | AC-136 | metrics/audit pages at 1280x800 and 360x800 | tables, chart alternatives, axe clean |
| TEST-1209 | AC-137 | 400/403/429/5xx and empty range | mapped messages, preserved range, focus alert |
| TEST-1210 | AC-191 | banner impression/click and replay | +1 each; no double count |
| TEST-1211 | AC-192 | metrics/dashboard/retention audit | banner/comment/rating/job series; 15-day retention; no PII |
| TEST-1212 | AC-225 | compose config; dashboard asset; Prometheus retention; proxy routes | assets present; 15d; no `/actuator/**` route |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`observability-config` = `bash -lc "docker compose -f infra/docker-compose.yml config --quiet && test -f infra/grafana/provisioning/dashboards/marketplace-overview.json && grep -Eq 'retention[=: ]+15d' infra/prometheus/prometheus.yml"`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-012`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/admin-metrics`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-130…AC-138, AC-191, AC-192 and AC-225 verified; `docker compose` starts Prometheus and Grafana, the
Marketplace overview dashboard loads, and Prometheus raw-metric retention is 15 days; the configuration check
passes; no blocker/major findings; no PII in metrics or logs; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-005 answered 2026-12-11**: retention is 90 days for logs and 24 months for audit and metrics, kept as
configuration with those defaults. **Q-008 answered**: banner impressions and clicks are aggregated per
banner per day without cookies or identifiers. **Q-014 answered 2026-12-13**: Prometheus + Grafana in
Docker Compose with one simple Marketplace overview dashboard; raw metrics retained 15 days; aggregated
business metrics 24 months; no alerting, log aggregation or hosted APM (ADR-013). Review: same-session QA
pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-136, AC-137.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/admin/metrics`, `/admin/audit`.
- **Layout and copy:** metrics page with From/To date inputs and "Apply"; metric cards with name, latest value and a simple trend; audit table with Time, Actor, Action, Target, Reason; copy "Aggregated data only - no personal information."
- **Components and tokens:** `FormField`, `Input type=date`, `Button`, `Card`, `DataTable`, `Pagination`, `StatusBadge`, `Alert`, `EmptyState`, `Skeleton`.
- **Forms and validation:** date range required, `from <= to`, maximum range; invalid range inline error; no auto-refresh.
- **State matrix:** loading; empty range; populated; 400 invalid range; 403 no-access; 429; 5xx/503 retry; success.
- **Accessibility and responsive:** chart values also available as text/table; no colour-only series; table caption; cards at 360 px; axe clean.
- **Browser scenarios and evidence:** admin opens metrics with data and with an empty range; invalid range; audit query; non-admin sees no-access. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-136, AC-137.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-136 and AC-137.
- Any candidate change invalidates all previous reviews.
