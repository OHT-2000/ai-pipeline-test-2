-- FEAT-011 marketing banners: banner (DB-022) and aggregate daily statistics (DB-023).
-- Forward-only and additive; no backfill.

CREATE TABLE banner (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    title      varchar(120) NOT NULL,
    media_id   uuid NOT NULL REFERENCES media_upload (id),
    alt_text   varchar(200) NOT NULL,
    target_url text NOT NULL,
    slot       text NOT NULL CHECK (slot IN ('HOME_HERO','CATALOG_SIDE','LISTING_DETAIL')),
    active     boolean NOT NULL DEFAULT true,
    priority   integer NOT NULL DEFAULT 100,
    max_clicks integer CHECK (max_clicks IS NULL OR max_clicks >= 1),
    starts_at  timestamptz NOT NULL,
    ends_at    timestamptz NOT NULL,
    created_by uuid NOT NULL REFERENCES app_user (id),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz,
    version    integer NOT NULL DEFAULT 0,
    CONSTRAINT chk_banner_window CHECK (ends_at > starts_at),
    CONSTRAINT chk_banner_target CHECK (target_url LIKE 'https://%' AND char_length(target_url) <= 2048),
    CONSTRAINT chk_banner_alt CHECK (char_length(btrim(alt_text)) BETWEEN 5 AND 200)
);
CREATE INDEX idx_banner_serving ON banner (slot, active, starts_at, ends_at);

CREATE TABLE banner_daily_stat (
    banner_id   uuid NOT NULL REFERENCES banner (id) ON DELETE CASCADE,
    stat_date   date NOT NULL,
    impressions bigint NOT NULL DEFAULT 0 CHECK (impressions >= 0),
    clicks      bigint NOT NULL DEFAULT 0 CHECK (clicks >= 0),
    PRIMARY KEY (banner_id, stat_date)
);
