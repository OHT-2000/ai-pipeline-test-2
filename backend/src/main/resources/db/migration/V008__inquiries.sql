-- FEAT-009: buyer-seller inquiry threads and messages.
-- Forward-only and additive; no backfill.

CREATE TABLE inquiry_thread (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id      uuid NOT NULL REFERENCES listing (id),
    buyer_id        uuid NOT NULL REFERENCES app_user (id),
    seller_id       uuid NOT NULL REFERENCES app_user (id),
    status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
    last_message_at timestamptz NOT NULL DEFAULT now(),
    closed_at       timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         integer NOT NULL DEFAULT 0,
    CONSTRAINT uq_thread_listing_buyer UNIQUE (listing_id, buyer_id),
    CONSTRAINT chk_thread_parties CHECK (buyer_id <> seller_id),
    CONSTRAINT chk_thread_closed_at CHECK (status <> 'CLOSED' OR closed_at IS NOT NULL)
);
CREATE INDEX idx_thread_buyer_activity ON inquiry_thread (buyer_id, last_message_at DESC, id DESC);
CREATE INDEX idx_thread_seller_activity ON inquiry_thread (seller_id, last_message_at DESC, id DESC);

CREATE TABLE inquiry_message (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    thread_id  uuid NOT NULL REFERENCES inquiry_thread (id) ON DELETE CASCADE,
    sender_id  uuid NOT NULL REFERENCES app_user (id),
    body       text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,
    deleted_by uuid REFERENCES app_user (id),
    CONSTRAINT chk_message_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 2000),
    CONSTRAINT chk_message_soft_delete CHECK (
        (deleted_at IS NULL AND deleted_by IS NULL)
        OR (deleted_at IS NOT NULL AND deleted_by IS NOT NULL)
    )
);
CREATE INDEX idx_message_thread_history ON inquiry_message (thread_id, created_at, id)
    WHERE deleted_at IS NULL;
CREATE INDEX idx_message_sender ON inquiry_message (sender_id) WHERE deleted_at IS NULL;
