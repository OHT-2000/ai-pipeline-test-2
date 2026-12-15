-- FEAT-005 selling: category seed, listings, auction terms, media and revisions.
-- Forward-only and additive.

INSERT INTO category (slug, name, sort_order) VALUES
    ('electronics', 'Electronics', 10),
    ('fashion', 'Fashion', 20),
    ('home-garden', 'Home & Garden', 30),
    ('collectibles', 'Collectibles', 40),
    ('other', 'Other', 99)
ON CONFLICT (slug) DO NOTHING;

CREATE TABLE listing (
    id                    uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id             uuid NOT NULL REFERENCES app_user (id),
    category_id           uuid NOT NULL REFERENCES category (id),
    title                 varchar(120) NOT NULL,
    description           text NOT NULL,
    condition             text NOT NULL CHECK (condition IN ('NEW','LIKE_NEW','GOOD','FAIR','FOR_PARTS')),
    sale_mode             text NOT NULL CHECK (sale_mode IN ('FIXED_PRICE','AUCTION')),
    status                text NOT NULL DEFAULT 'DRAFT'
                          CHECK (status IN ('DRAFT','ACTIVE','SUSPENDED','ARCHIVED','SOLD','EXPIRED')),
    price_minor           bigint,
    currency              char(3) NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    suspended_reason_code text,
    published_at          timestamptz,
    archived_at           timestamptz,
    sold_at               timestamptz,
    expired_at            timestamptz,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    version               integer NOT NULL DEFAULT 0,
    CONSTRAINT chk_listing_title CHECK (char_length(btrim(title)) BETWEEN 5 AND 120),
    CONSTRAINT chk_listing_description CHECK (char_length(description) BETWEEN 20 AND 4000),
    CONSTRAINT chk_listing_price_mode CHECK (
        (sale_mode = 'FIXED_PRICE' AND price_minor BETWEEN 100 AND 100000000)
        OR (sale_mode = 'AUCTION' AND price_minor IS NULL)
    ),
    CONSTRAINT chk_listing_suspended_reason CHECK (
        status <> 'SUSPENDED' OR suspended_reason_code IS NOT NULL
    )
);
CREATE INDEX idx_listing_catalog_newest ON listing (created_at DESC, id DESC) WHERE status = 'ACTIVE';
CREATE INDEX idx_listing_category ON listing (category_id, created_at DESC) WHERE status = 'ACTIVE';
CREATE INDEX idx_listing_seller ON listing (seller_id, status, updated_at DESC);
CREATE INDEX idx_listing_status ON listing (status);

CREATE TABLE auction (
    listing_id          uuid PRIMARY KEY REFERENCES listing (id) ON DELETE CASCADE,
    start_price_minor   bigint NOT NULL CHECK (start_price_minor BETWEEN 1 AND 100000000),
    reserve_price_minor bigint CHECK (reserve_price_minor BETWEEN 1 AND 100000000),
    buy_now_price_minor bigint CHECK (buy_now_price_minor BETWEEN 1 AND 100000000),
    min_increment_minor bigint NOT NULL CHECK (min_increment_minor BETWEEN 1 AND 100000),
    starts_at           timestamptz NOT NULL,
    ends_at             timestamptz NOT NULL,
    status              text NOT NULL DEFAULT 'SCHEDULED'
                        CHECK (status IN ('SCHEDULED','OPEN','CLOSED_SOLD','CLOSED_UNSOLD','CANCELLED')),
    current_high_bid_id uuid,
    bid_count           integer NOT NULL DEFAULT 0 CHECK (bid_count >= 0),
    version             integer NOT NULL DEFAULT 0,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_auction_window CHECK (ends_at > starts_at),
    CONSTRAINT chk_auction_reserve CHECK (
        reserve_price_minor IS NULL OR reserve_price_minor >= start_price_minor
    ),
    CONSTRAINT chk_auction_buy_now CHECK (
        buy_now_price_minor IS NULL OR (
            buy_now_price_minor >= start_price_minor + min_increment_minor
            AND (reserve_price_minor IS NULL OR buy_now_price_minor >= reserve_price_minor)
        )
    )
);
CREATE INDEX idx_auction_close ON auction (status, ends_at) WHERE status IN ('OPEN','SCHEDULED');

CREATE TABLE media_upload (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id     uuid NOT NULL REFERENCES app_user (id),
    storage_path text NOT NULL UNIQUE,
    purpose      text NOT NULL CHECK (purpose IN ('LISTING','BANNER')),
    content_type text NOT NULL,
    byte_size    bigint NOT NULL CHECK (byte_size BETWEEN 1 AND 5242880),
    width        integer,
    height       integer,
    status       text NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING','READY','ATTACHED','DELETED')),
    created_at   timestamptz NOT NULL DEFAULT now(),
    completed_at timestamptz,
    CONSTRAINT chk_media_dimensions CHECK (
        width IS NULL OR (width BETWEEN 400 AND 6000 AND height BETWEEN 400 AND 6000)
    )
);
CREATE INDEX idx_media_owner ON media_upload (owner_id, created_at DESC);
CREATE INDEX idx_media_orphans ON media_upload (status, created_at) WHERE status IN ('PENDING','READY');

CREATE TABLE listing_image (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id   uuid NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    media_id     uuid NOT NULL UNIQUE REFERENCES media_upload (id),
    object_key   text NOT NULL,
    content_type text NOT NULL,
    byte_size    bigint NOT NULL,
    width        integer NOT NULL,
    height       integer NOT NULL,
    position     integer NOT NULL CHECK (position BETWEEN 0 AND 7),
    is_primary   boolean NOT NULL DEFAULT false,
    created_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (listing_id, position)
);
CREATE UNIQUE INDEX uq_listing_image_primary ON listing_image (listing_id) WHERE is_primary;

CREATE TABLE listing_revision (
    id             bigserial PRIMARY KEY,
    listing_id     uuid NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    revision_no    integer NOT NULL,
    changed_by     uuid NOT NULL REFERENCES app_user (id),
    changed_at     timestamptz NOT NULL DEFAULT now(),
    change_summary text NOT NULL,
    snapshot       jsonb NOT NULL,
    UNIQUE (listing_id, revision_no)
);

-- FEAT-008 owns marketplace_order. These helpers keep archive/delete safe before
-- that table exists and enforce the rules once it does.
CREATE OR REPLACE FUNCTION listing_has_active_order(p_listing_id uuid) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    IF to_regclass('public.marketplace_order') IS NULL THEN
        RETURN false;
    END IF;
    RETURN EXISTS (
        SELECT 1 FROM marketplace_order
        WHERE listing_id = p_listing_id AND status IN ('AWAITING_PAYMENT','PAID')
    );
END;
$$;

CREATE OR REPLACE FUNCTION listing_has_any_order(p_listing_id uuid) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    IF to_regclass('public.marketplace_order') IS NULL THEN
        RETURN false;
    END IF;
    RETURN EXISTS (SELECT 1 FROM marketplace_order WHERE listing_id = p_listing_id);
END;
$$;
