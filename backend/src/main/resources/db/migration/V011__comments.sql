-- FEAT-014 listing comments (DB-029).
-- Forward-only and additive. Comments are soft-deleted only; baseline-4 never hard-deletes them.

CREATE TABLE listing_comment (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id uuid NOT NULL REFERENCES listing (id),
    author_id  uuid NOT NULL REFERENCES app_user (id),
    body       varchar(1000) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    edited_at  timestamptz,
    version    integer NOT NULL DEFAULT 0,
    deleted_at timestamptz,
    deleted_by uuid REFERENCES app_user (id),
    CONSTRAINT chk_comment_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 1000),
    CONSTRAINT chk_comment_version CHECK (version >= 0),
    CONSTRAINT chk_comment_deleted_by CHECK (deleted_at IS NOT NULL OR deleted_by IS NULL)
);

-- Public thread reads are newest first and ignore soft-deleted rows (RULE-1402, INV-12).
CREATE INDEX idx_comment_listing_visible ON listing_comment (listing_id, created_at DESC, id DESC)
    WHERE deleted_at IS NULL;
CREATE INDEX idx_comment_author ON listing_comment (author_id, created_at DESC);
