-- FEAT-012 telemetry: aggregated business metrics (DB-024) and job-observability indexes (DB-027).
-- Forward-only and additive; no backfill. audit_log indexes are owned by V001 and reused unchanged.

CREATE TABLE metric_daily (
    metric_name text NOT NULL,
    stat_date   date NOT NULL,
    value       bigint NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (metric_name, stat_date)
);
CREATE INDEX idx_metric_date ON metric_daily (stat_date, metric_name);

-- Failed scheduled runs are read by the admin metrics API and operational dashboards.
CREATE INDEX idx_job_run_status ON scheduled_job_run (status, started_at DESC);
