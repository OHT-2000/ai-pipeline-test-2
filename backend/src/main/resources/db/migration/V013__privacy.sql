-- FEAT-013 privacy lifecycle (DB-025, DB-028, DB-029): privacy requests and retention indexes.
-- Forward-only and additive; no backfill. Anonymization support columns on app_user are owned by V002.

-- AC-143: access tokens issued before this instant are rejected after erasure request/cancel.
ALTER TABLE app_user ADD COLUMN session_invalid_before timestamptz;

CREATE TABLE privacy_request (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    type              text NOT NULL CHECK (type IN ('EXPORT','ERASURE')),
    status            text NOT NULL CHECK (status IN ('REQUESTED','DEFERRED','COMPLETED','CANCELLED')),
    requested_at      timestamptz NOT NULL DEFAULT now(),
    completed_at      timestamptz,
    cancelled_at      timestamptz,
    grace_ends_at     timestamptz,
    deferral_reason   varchar(200),
    deferred_until    timestamptz,
    archive_path      text,
    archive_expires_at timestamptz,
    status_updated_at timestamptz,
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           integer NOT NULL DEFAULT 0,
    CONSTRAINT chk_privacy_completed CHECK (status <> 'COMPLETED' OR completed_at IS NOT NULL),
    CONSTRAINT chk_privacy_cancelled CHECK (status <> 'CANCELLED' OR cancelled_at IS NOT NULL),
    CONSTRAINT chk_privacy_erasure_grace CHECK (type <> 'ERASURE' OR grace_ends_at IS NOT NULL),
    CONSTRAINT chk_privacy_deferred CHECK (
        status <> 'DEFERRED' OR (deferral_reason IS NOT NULL AND deferred_until IS NOT NULL)
    ),
    CONSTRAINT chk_privacy_archive CHECK (archive_path IS NULL OR type = 'EXPORT')
);

-- One open request per user and type (DB-025).
CREATE UNIQUE INDEX uq_privacy_open_request ON privacy_request (user_id, type)
    WHERE status IN ('REQUESTED','DEFERRED');
CREATE INDEX idx_privacy_user ON privacy_request (user_id, requested_at DESC);
CREATE INDEX idx_privacy_admin ON privacy_request (type, status, requested_at DESC);
CREATE INDEX idx_privacy_due ON privacy_request (grace_ends_at)
    WHERE type = 'ERASURE' AND status IN ('REQUESTED','DEFERRED');

-- Retention scans (DB-028). idempotency_key.created_at is already indexed by V001.
CREATE INDEX idx_refresh_expiry_retention ON refresh_token (expires_at);
CREATE INDEX idx_login_attempt_age ON login_attempt (attempted_at);
CREATE INDEX idx_metric_retention ON metric_daily (stat_date);
