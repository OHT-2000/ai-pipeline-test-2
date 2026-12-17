-- FEAT-010 moderation: reports (DB-019) and the immutable moderation action log (DB-020).
-- Forward-only and additive; no backfill. audit_log indexes are owned by V001 and reused unchanged.

CREATE TABLE report (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id  uuid NOT NULL REFERENCES listing (id),
    reporter_id uuid NOT NULL REFERENCES app_user (id),
    reason_code text NOT NULL
                CHECK (reason_code IN ('PROHIBITED_ITEM','FRAUD','MISLEADING','OFFENSIVE','SPAM','OTHER')),
    details     varchar(1000),
    status      text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','ACTIONED','DISMISSED')),
    created_at  timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz,
    resolved_by uuid REFERENCES app_user (id)
);

-- One open report per reporter and listing (RULE-1001). Resolved reports stay as history.
CREATE UNIQUE INDEX uq_report_open ON report (listing_id, reporter_id) WHERE status = 'OPEN';
CREATE INDEX idx_report_queue ON report (status, created_at);
CREATE INDEX idx_report_listing ON report (listing_id, created_at DESC);
CREATE INDEX idx_report_reporter ON report (reporter_id, created_at DESC);

CREATE TABLE moderation_action (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    moderator_id uuid NOT NULL REFERENCES app_user (id),
    target_type  text NOT NULL CHECK (target_type IN ('LISTING','USER','COMMENT','REPORT')),
    target_id    uuid NOT NULL,
    action       text NOT NULL CHECK (action IN
                 ('HIDE_LISTING','RESTORE_LISTING','SUSPEND_USER','UNSUSPEND_USER','DISMISS_REPORT',
                  'RESOLVE_REPORT','DELETE_COMMENT')),
    reason_code  text NOT NULL,
    notes        varchar(1000),
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_moderation_report_target CHECK (
        action NOT IN ('DISMISS_REPORT','RESOLVE_REPORT') OR target_type = 'REPORT'
    )
);
CREATE INDEX idx_moderation_target ON moderation_action (target_type, target_id, created_at DESC);
CREATE INDEX idx_moderation_actor ON moderation_action (moderator_id, created_at DESC);
CREATE INDEX idx_moderation_created ON moderation_action (created_at DESC);

CREATE TRIGGER trg_moderation_action_no_update BEFORE UPDATE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_moderation_action_no_delete BEFORE DELETE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
