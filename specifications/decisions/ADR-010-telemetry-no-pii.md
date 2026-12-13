# ADR-010 — PII-free telemetry: Micrometer/Prometheus plus aggregated business metrics

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "telemetry metrics" and "EU GDPR"; RULE-1201…RULE-1205; Q-008

## Context
The brief asks for telemetry metrics while requiring GDPR-compliant personal-data handling. Stakeholders
want counts (registrations, listings, bids, orders, banner performance), not individual tracking.

## Decision
- Technical metrics via Micrometer with the Prometheus registry at `/actuator/prometheus`
  (network-restricted).
- Structured JSON logs with correlation id, route template, status and duration; no request bodies, no
  emails, no tokens, no IPs (only a truncated hash if abuse analysis requires it).
- Business counters aggregated per UTC day into `metric_daily`, incremented idempotently from domain
  events; the admin dashboard reads aggregates only.
- Banner impressions/clicks counted per banner per day with no cookie or identifier.
- A unit test scans the logging configuration and DTOs against a PII deny-list; retention per RULE-1204.

## Alternatives considered
- Full product analytics SDK: rejected — third-party cookies, consent complexity, GDPR exposure.
- Per-user event store: rejected — high personal-data risk, not needed for the stated metrics.
- Log-based dashboards only: rejected — fragile parsing and no stable business counters.

## Consequences
- No per-user funnel analysis in baseline 1; aggregates only.
- Metrics are eventually consistent (5 min flush) — acceptable for a dashboard.
- Retention jobs must cover `metric_daily`, `banner_daily_stat` and logs.
