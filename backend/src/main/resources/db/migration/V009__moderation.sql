-- FEAT-010 moderation: reports (DB-019) and the immutable moderation action log (DB-020).
-- Forward-only and additive; no backfill. audit_log indexes are owned by V001 and reused unchanged.

CREATE TABLE report (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id        uuid NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    reporter_id       uuid NOT NULL REFERENCES app_user (id),
    reason_code       varchar(40) NOT NULL
                      CHECK (reason_code IN ('PROHIBITED_ITEM','FRAUD','MISLEADING','OFFENSIVE','SPAM','OTHER')),
    details           text,
    status            text NOT NULL DEFAULT 'OPEN'
                      CHECK (status IN ('OPEN','ACTIONED','DISMISSED')),
    resolution_notes  text,
    resolved_by       uuid REFERENCES app_user (id),
    resolved_at       timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_report_details CHECK (details IS NULL OR char_length(details) <= 1000),
    CONSTRAINT chk_report_resolution_notes CHECK (
        resolution_notes IS NULL OR char_length(resolution_notes) <= 1000
    ),
    CONSTRAINT chk_report_resolution CHECK (
        (status = 'OPEN' AND resolved_at IS NULL AND resolved_by IS NULL)
        OR (status <> 'OPEN' AND resolved_at IS NOT NULL AND resolved_by IS NOT NULL)
    )
);

-- One open report per reporter and listing (RULE-1001). Resolved reports stay as history.
CREATE UNIQUE INDEX uq_report_open ON report (listing_id, reporter_id) WHERE status = 'OPEN';
CREATE INDEX idx_report_queue ON report (status, created_at, id) WHERE status = 'OPEN';
CREATE INDEX idx_report_listing ON report (listing_id, created_at DESC);
CREATE INDEX idx_report_reporter ON report (reporter_id, created_at DESC);

CREATE TABLE moderation_action (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id    uuid NOT NULL REFERENCES app_user (id),
    actor_roles text,
    action      varchar(40) NOT NULL
                CHECK (action IN ('HIDE_LISTING','RESTORE_LISTING','SUSPEND_USER','UNSUSPEND_USER',
                                  'RESOLVE_REPORT','DELETE_COMMENT')),
    target_type varchar(20) NOT NULL CHECK (target_type IN ('LISTING','USER','COMMENT','REPORT')),
    target_id   uuid NOT NULL,
    reason_code varchar(40) NOT NULL
                CHECK (reason_code IN ('PROHIBITED_ITEM','FRAUD','MISLEADING','OFFENSIVE','SPAM','OTHER')),
    notes       text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_moderation_action_notes CHECK (notes IS NULL OR char_length(notes) <= 1000)
);
CREATE INDEX idx_moderation_action_target ON moderation_action (target_type, target_id, created_at DESC);
CREATE INDEX idx_moderation_action_actor ON moderation_action (actor_id, created_at DESC);
CREATE INDEX idx_moderation_action_created ON moderation_action (created_at DESC);

CREATE TRIGGER trg_moderation_action_no_update BEFORE UPDATE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_moderation_action_no_delete BEFORE DELETE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
