-- FEAT-001 platform foundation (DB-021, DB-026, DB-027)
-- Forward-only and additive. Foreign keys to app_user are added by V002 once identity exists.

CREATE EXTENSION IF NOT EXISTS citext;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE OR REPLACE FUNCTION reject_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TABLE audit_log (
    id             bigserial PRIMARY KEY,
    actor_id       uuid,
    actor_roles    text,
    action         varchar(60) NOT NULL,
    target_type    varchar(30),
    target_id      uuid,
    reason_code    varchar(40),
    metadata       jsonb NOT NULL DEFAULT '{}'::jsonb,
    correlation_id varchar(64),
    created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_target ON audit_log (target_type, target_id, created_at DESC);
CREATE INDEX idx_audit_actor ON audit_log (actor_id, created_at DESC);
CREATE INDEX idx_audit_created ON audit_log (created_at);

CREATE TABLE idempotency_key (
    user_id         uuid NOT NULL,
    key             varchar(64) NOT NULL,
    endpoint        varchar(120) NOT NULL,
    request_hash    text NOT NULL,
    response_status integer,
    response_body   jsonb,
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);
CREATE INDEX idx_idempotency_age ON idempotency_key (created_at);

CREATE TABLE scheduled_job_run (
    id            bigserial PRIMARY KEY,
    job_name      varchar(60) NOT NULL,
    started_at    timestamptz NOT NULL DEFAULT now(),
    finished_at   timestamptz,
    claimed_count integer NOT NULL DEFAULT 0,
    failed_count  integer NOT NULL DEFAULT 0,
    status        text NOT NULL DEFAULT 'RUNNING' CHECK (status IN ('RUNNING','SUCCESS','FAILED'))
);
CREATE INDEX idx_job_run ON scheduled_job_run (job_name, started_at DESC);

CREATE TRIGGER trg_audit_no_update BEFORE UPDATE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_audit_no_delete BEFORE DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
