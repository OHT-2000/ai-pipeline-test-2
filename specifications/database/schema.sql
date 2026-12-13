-- Target schema (PostgreSQL 16) — DECLARATIVE ONLY, NOT EXECUTED.
-- Baseline: marketplace-v2-baseline-4. Status: candidate, pending Product Owner approval.
-- Realized by Flyway migrations V001..V013 (see specifications/database/migrations.md).
-- Money: amount_minor BIGINT (EUR cents). Time: timestamptz, UTC.

CREATE EXTENSION IF NOT EXISTS citext;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ---------------------------------------------------------------- immutability
CREATE OR REPLACE FUNCTION reject_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

-- ------------------------------------------------------------------ DB-001 user
CREATE TABLE app_user (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email             citext NOT NULL UNIQUE,
    password_hash     text,
    display_name      varchar(80) NOT NULL,
    phone_e164        varchar(20),
    city              varchar(80),
    contact_sharing_enabled    boolean NOT NULL DEFAULT false,
    contact_sharing_updated_at timestamptz,
    status            text NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE','SUSPENDED','PENDING_DELETION','DELETED')),
    email_verified_at timestamptz,
    last_login_at     timestamptz,
    anonymized_at     timestamptz,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           integer NOT NULL DEFAULT 0,
    CONSTRAINT chk_user_display_name CHECK (char_length(btrim(display_name)) BETWEEN 1 AND 80),
    CONSTRAINT chk_user_deleted_anonymized CHECK (
        status <> 'DELETED'
        OR (email LIKE 'deleted+%@invalid' AND display_name = 'Deleted user'
            AND password_hash IS NULL AND phone_e164 IS NULL AND city IS NULL
            AND contact_sharing_enabled = false AND anonymized_at IS NOT NULL)
    ),
    CONSTRAINT chk_user_active_has_credentials CHECK (
        status IN ('DELETED','PENDING_DELETION') OR password_hash IS NOT NULL
    )
);
CREATE INDEX idx_user_status ON app_user (status);
CREATE INDEX idx_user_contact_sharing ON app_user (contact_sharing_enabled) WHERE contact_sharing_enabled;

-- ------------------------------------------------------------- DB-002 user_role
CREATE TABLE user_role (
    user_id    uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role       text NOT NULL CHECK (role IN ('SELLER','MODERATOR','ADMIN')),
    granted_by uuid REFERENCES app_user (id),
    granted_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role)
);
CREATE INDEX idx_user_role_role ON user_role (role);

-- -------------------------------------------------------- DB-003 refresh_token
CREATE TABLE refresh_token (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    family_id       uuid NOT NULL,
    token_hash      bytea NOT NULL UNIQUE,
    issued_at       timestamptz NOT NULL DEFAULT now(),
    expires_at      timestamptz NOT NULL,
    revoked_at      timestamptz,
    replaced_by_id  uuid REFERENCES refresh_token (id),
    user_agent_hash text,
    ip_hash         text,
    CONSTRAINT chk_refresh_expiry CHECK (expires_at > issued_at)
);
CREATE INDEX idx_refresh_family ON refresh_token (family_id);
CREATE INDEX idx_refresh_user ON refresh_token (user_id, expires_at DESC);

-- -------------------------------------------------------- DB-004 consent_record
CREATE TABLE consent_record (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    consent_type     text NOT NULL CHECK (consent_type IN ('TERMS','PRIVACY','MARKETING','CONTACT_SHARING')),
    document_version varchar(20) NOT NULL,
    granted_at       timestamptz NOT NULL DEFAULT now(),
    revoked_at       timestamptz,
    source           varchar(20) NOT NULL DEFAULT 'WEB'
);
CREATE INDEX idx_consent_user ON consent_record (user_id, consent_type, granted_at DESC);

-- --------------------------------------------------- DB-005 password_reset_token
CREATE TABLE password_reset_token (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash bytea NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_reset_expiry ON password_reset_token (expires_at);

-- ----------------------------------------------------------- DB-006 login_attempt
CREATE TABLE login_attempt (
    id           bigserial PRIMARY KEY,
    user_id      uuid REFERENCES app_user (id) ON DELETE SET NULL,
    email_hash   text NOT NULL,
    ip_hash      text,
    success      boolean NOT NULL,
    attempted_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_login_attempt_lockout ON login_attempt (email_hash, attempted_at DESC);

-- -------------------------------------------------------------- DB-007 category
CREATE TABLE category (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slug       citext NOT NULL UNIQUE,
    name       varchar(60) NOT NULL,
    sort_order integer NOT NULL DEFAULT 0,
    active     boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now()
);

-- --------------------------------------------------------------- DB-008 listing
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
    search_vector         tsvector GENERATED ALWAYS AS (
                              to_tsvector('simple', coalesce(title,'') || ' ' || coalesce(description,''))
                          ) STORED,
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
CREATE INDEX idx_listing_search ON listing USING gin (search_vector);
CREATE INDEX idx_listing_status ON listing (status);

-- ---------------------------------------------------------- DB-010 media_upload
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

-- ---------------------------------------------------------- DB-009 listing_image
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

-- ------------------------------------------------------- DB-011 listing_revision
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

-- --------------------------------------------------------------- DB-012 auction
CREATE TABLE auction (
    listing_id          uuid PRIMARY KEY REFERENCES listing (id),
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

-- ------------------------------------------------------------------- DB-013 bid
CREATE TABLE bid (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id   uuid NOT NULL REFERENCES auction (listing_id),
    bidder_id    uuid NOT NULL REFERENCES app_user (id),
    amount_minor bigint NOT NULL CHECK (amount_minor BETWEEN 1 AND 100000000),
    status       text NOT NULL DEFAULT 'ACTIVE'
                 CHECK (status IN ('ACTIVE','OUTBID','WON','LOST')),
    placed_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (listing_id, amount_minor)
);
CREATE INDEX idx_bid_history ON bid (listing_id, placed_at DESC);
CREATE INDEX idx_bid_bidder ON bid (bidder_id, placed_at DESC);
CREATE UNIQUE INDEX uq_bid_one_active ON bid (listing_id) WHERE status = 'ACTIVE';

ALTER TABLE auction
    ADD CONSTRAINT fk_auction_high_bid FOREIGN KEY (current_high_bid_id) REFERENCES bid (id);

CREATE OR REPLACE FUNCTION reject_bid_identity_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.amount_minor <> OLD.amount_minor OR NEW.listing_id <> OLD.listing_id
       OR NEW.bidder_id <> OLD.bidder_id OR NEW.placed_at <> OLD.placed_at THEN
        RAISE EXCEPTION 'bid identity and amount are immutable'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_bid_immutable BEFORE UPDATE ON bid
    FOR EACH ROW EXECUTE FUNCTION reject_bid_identity_change();
CREATE TRIGGER trg_bid_no_delete BEFORE DELETE ON bid
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();

-- ------------------------------------------------------ DB-014 marketplace_order
CREATE TABLE marketplace_order (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id       uuid NOT NULL REFERENCES listing (id),
    buyer_id         uuid NOT NULL REFERENCES app_user (id),
    seller_id        uuid NOT NULL REFERENCES app_user (id),
    origin           text NOT NULL CHECK (origin IN ('BUY_NOW','AUCTION_WIN')),
    sale_mode        text NOT NULL CHECK (sale_mode IN ('FIXED_PRICE','AUCTION')),
    item_price_minor bigint NOT NULL CHECK (item_price_minor BETWEEN 1 AND 100000000),
    fee_minor        bigint NOT NULL DEFAULT 0 CHECK (fee_minor >= 0),
    total_minor      bigint NOT NULL CHECK (total_minor > 0),
    currency         char(3) NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    status           text NOT NULL DEFAULT 'AWAITING_PAYMENT'
                     CHECK (status IN ('AWAITING_PAYMENT','PAID','COMPLETED','CANCELLED','EXPIRED')),
    payment_due_at   timestamptz NOT NULL,
    paid_at          timestamptz,
    completed_at     timestamptz,
    cancelled_at     timestamptz,
    cancel_reason    varchar(40),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    version          integer NOT NULL DEFAULT 0,
    CONSTRAINT chk_order_parties CHECK (buyer_id <> seller_id),
    CONSTRAINT chk_order_total CHECK (total_minor = item_price_minor + fee_minor),
    CONSTRAINT chk_order_paid_at CHECK (status NOT IN ('PAID','COMPLETED') OR paid_at IS NOT NULL),
    CONSTRAINT chk_order_completed_at CHECK (status <> 'COMPLETED' OR completed_at IS NOT NULL)
);
CREATE UNIQUE INDEX uq_order_active_listing ON marketplace_order (listing_id)
    WHERE status IN ('AWAITING_PAYMENT','PAID','COMPLETED');
CREATE INDEX idx_order_buyer ON marketplace_order (buyer_id, created_at DESC);
CREATE INDEX idx_order_seller ON marketplace_order (seller_id, created_at DESC);
CREATE INDEX idx_order_expiry ON marketplace_order (payment_due_at) WHERE status = 'AWAITING_PAYMENT';
CREATE INDEX idx_order_completion ON marketplace_order (paid_at) WHERE status = 'PAID';

-- --------------------------------------------------------------- DB-015 payment
CREATE TABLE payment (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id     uuid NOT NULL REFERENCES marketplace_order (id),
    provider     text NOT NULL DEFAULT 'SIMULATED' CHECK (provider = 'SIMULATED'),
    provider_ref text NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    status       text NOT NULL CHECK (status IN ('CAPTURED','FAILED')),
    captured_at  timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_payment_captured_at CHECK (status <> 'CAPTURED' OR captured_at IS NOT NULL)
);
CREATE UNIQUE INDEX uq_payment_captured ON payment (order_id) WHERE status = 'CAPTURED';

-- ---------------------------------------------------------- DB-016 ledger_entry
CREATE TABLE ledger_entry (
    id           bigserial PRIMARY KEY,
    order_id     uuid NOT NULL REFERENCES marketplace_order (id),
    account      text NOT NULL CHECK (account IN ('BUYER','SELLER','PLATFORM')),
    direction    text NOT NULL CHECK (direction IN ('DEBIT','CREDIT')),
    amount_minor bigint NOT NULL CHECK (amount_minor >= 0),
    created_at   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (order_id, account, direction)
);
CREATE INDEX idx_ledger_order ON ledger_entry (order_id);

-- -------------------------------------------------------- DB-017 inquiry_thread
CREATE TABLE inquiry_thread (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id      uuid NOT NULL REFERENCES listing (id),
    buyer_id        uuid NOT NULL REFERENCES app_user (id),
    seller_id       uuid NOT NULL REFERENCES app_user (id),
    status          text NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CLOSED')),
    created_at      timestamptz NOT NULL DEFAULT now(),
    last_message_at timestamptz NOT NULL DEFAULT now(),
    closed_at       timestamptz,
    UNIQUE (listing_id, buyer_id),
    CONSTRAINT chk_thread_parties CHECK (buyer_id <> seller_id)
);
CREATE INDEX idx_thread_buyer ON inquiry_thread (buyer_id, last_message_at DESC);
CREATE INDEX idx_thread_seller ON inquiry_thread (seller_id, last_message_at DESC);

-- ------------------------------------------------------- DB-018 inquiry_message
CREATE TABLE inquiry_message (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    thread_id  uuid NOT NULL REFERENCES inquiry_thread (id) ON DELETE CASCADE,
    sender_id  uuid NOT NULL REFERENCES app_user (id),
    body       varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    read_at    timestamptz,
    deleted_at timestamptz,
    deleted_by uuid REFERENCES app_user (id),
    CONSTRAINT chk_message_body CHECK (char_length(btrim(body)) BETWEEN 1 AND 2000)
);
CREATE INDEX idx_message_thread ON inquiry_message (thread_id, created_at) WHERE deleted_at IS NULL;
CREATE INDEX idx_message_deleted ON inquiry_message (deleted_at) WHERE deleted_at IS NOT NULL;

-- ------------------------------------------------------------------ DB-019 report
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
CREATE UNIQUE INDEX uq_report_open ON report (listing_id, reporter_id) WHERE status = 'OPEN';
CREATE INDEX idx_report_queue ON report (status, created_at);

-- -------------------------------------------------------- DB-020 moderation_action
CREATE TABLE moderation_action (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    moderator_id uuid NOT NULL REFERENCES app_user (id),
    target_type  text NOT NULL CHECK (target_type IN ('LISTING','USER','COMMENT','REPORT')),
    target_id    uuid NOT NULL,
    action       text NOT NULL CHECK (action IN
                 ('HIDE_LISTING','RESTORE_LISTING','SUSPEND_USER','UNSUSPEND_USER','DISMISS_REPORT','RESOLVE_REPORT','DELETE_COMMENT')),
    reason_code  text NOT NULL,
    notes        varchar(1000),
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_moderation_report_target CHECK (
        action NOT IN ('DISMISS_REPORT','RESOLVE_REPORT') OR target_type = 'REPORT'
    )
);
CREATE INDEX idx_moderation_target ON moderation_action (target_type, target_id, created_at DESC);

-- --------------------------------------------------------------- DB-021 audit_log
CREATE TABLE audit_log (
    id             bigserial PRIMARY KEY,
    actor_id       uuid REFERENCES app_user (id),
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

-- ------------------------------------------------------------------ DB-022 banner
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

-- --------------------------------------------------------- DB-023 banner_daily_stat
CREATE TABLE banner_daily_stat (
    banner_id   uuid NOT NULL REFERENCES banner (id) ON DELETE CASCADE,
    stat_date   date NOT NULL,
    impressions bigint NOT NULL DEFAULT 0 CHECK (impressions >= 0),
    clicks      bigint NOT NULL DEFAULT 0 CHECK (clicks >= 0),
    PRIMARY KEY (banner_id, stat_date)
);

-- ------------------------------------------------------------ DB-028 order_rating
CREATE TABLE order_rating (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id   uuid NOT NULL UNIQUE REFERENCES marketplace_order (id),
    listing_id uuid NOT NULL REFERENCES listing (id),
    buyer_id   uuid NOT NULL REFERENCES app_user (id),
    stars      smallint NOT NULL CHECK (stars BETWEEN 1 AND 5),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_rating_listing ON order_rating (listing_id);

-- ---------------------------------------------------------- DB-029 listing_comment
CREATE TABLE listing_comment (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id uuid NOT NULL REFERENCES listing (id),
    author_id  uuid NOT NULL REFERENCES app_user (id),
    body       varchar(1000) NOT NULL CHECK (char_length(btrim(body)) BETWEEN 1 AND 1000),
    created_at timestamptz NOT NULL DEFAULT now(),
    edited_at  timestamptz,
    version    integer NOT NULL DEFAULT 0,
    deleted_at timestamptz,
    deleted_by uuid REFERENCES app_user (id)
);
CREATE INDEX idx_comment_listing ON listing_comment (listing_id, created_at) WHERE deleted_at IS NULL;
CREATE INDEX idx_comment_author ON listing_comment (author_id, created_at DESC);

-- ------------------------------------------------------------- DB-024 metric_daily
CREATE TABLE metric_daily (
    metric_name text NOT NULL,
    stat_date   date NOT NULL,
    value       bigint NOT NULL DEFAULT 0,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (metric_name, stat_date)
);
CREATE INDEX idx_metric_date ON metric_daily (stat_date, metric_name);

-- --------------------------------------------------------- DB-025 privacy_request
CREATE TABLE privacy_request (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    request_type        text NOT NULL CHECK (request_type IN ('EXPORT','ERASURE')),
    status              text NOT NULL DEFAULT 'REQUESTED'
                        CHECK (status IN ('REQUESTED','COMPLETED','CANCELLED','DEFERRED')),
    requested_at        timestamptz NOT NULL DEFAULT now(),
    completed_at        timestamptz,
    artifact_key        text,
    artifact_expires_at timestamptz,
    deferral_reason     varchar(200)
);
CREATE UNIQUE INDEX uq_privacy_open ON privacy_request (user_id, request_type)
    WHERE status IN ('REQUESTED','DEFERRED');
CREATE INDEX idx_privacy_due ON privacy_request (status, requested_at);

-- --------------------------------------------------------- DB-026 idempotency_key
CREATE TABLE idempotency_key (
    user_id         uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    key             varchar(64) NOT NULL,
    endpoint        varchar(120) NOT NULL,
    request_hash    text NOT NULL,
    response_status integer,
    response_body   jsonb,
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);
CREATE INDEX idx_idempotency_age ON idempotency_key (created_at);

-- ------------------------------------------------------ DB-027 scheduled_job_run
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

-- ------------------------------------------------- append-only enforcement
CREATE TRIGGER trg_audit_no_update BEFORE UPDATE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_audit_no_delete BEFORE DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_moderation_no_update BEFORE UPDATE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_moderation_no_delete BEFORE DELETE ON moderation_action
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_ledger_no_update BEFORE UPDATE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_ledger_no_delete BEFORE DELETE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_rating_no_update BEFORE UPDATE ON order_rating
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_rating_no_delete BEFORE DELETE ON order_rating
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();

-- ------------------------------------------------------------ seed categories
INSERT INTO category (slug, name, sort_order) VALUES
    ('electronics', 'Electronics', 10),
    ('fashion', 'Fashion', 20),
    ('home-garden', 'Home & Garden', 30),
    ('collectibles', 'Collectibles', 40),
    ('other', 'Other', 99);
