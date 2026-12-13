# ADR-013 — Local Prometheus and Grafana for POC observability

- Status: accepted by Product Owner Q-014, 2026-12-13; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13
- Requirements: NFR-008; Q-014

## Context
The application already exposes Micrometer metrics at `/actuator/prometheus` and structured JSON logs.
The POC needs a simple operational dashboard and a bounded metrics retention period without adding a
production observability platform.

## Decision
- Add `prometheus` and `grafana` services to `infra/docker-compose.yml`.
- Prometheus scrapes `backend:8080/actuator/prometheus` every 15 s and retains raw time series for 15 days
  in a named `prometheus-data` volume.
- Grafana is provisioned with one **Marketplace overview** dashboard covering:
  - HTTP request rate, error rate and latency;
  - login failures and account lockouts;
  - auction-close job runs and failures;
  - active SSE connections;
  - database connection-pool usage;
  - media-volume usage;
  - order/payment failures.
- Aggregated business metrics remain in `metric_daily` for 24 months (Q-005) and are read through the
  admin metrics API; Prometheus is not the business-metrics system of record.
- No Alertmanager, Loki, Tempo or hosted APM in baseline 1. Logs remain structured JSON files with 90-day
  retention (Q-005).

## Alternatives considered
- Metrics endpoint only: simplest, but no dashboard or retention.
- Full Prometheus/Grafana/Loki/Tempo/Alertmanager stack: more capable, but too heavy for the POC.
- Hosted APM: external dependency and credentials, outside POC scope.

## Consequences
- Two additional containers and two named volumes in local development.
- No alerting or long-term raw metric retention; the 15-day window is configurable.
- The Grafana dashboard is operational tooling, not a product feature; no PII is displayed.
