-- FEAT-008: orders, simulated payments, ledger and ratings.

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

CREATE TABLE order_rating (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id   uuid NOT NULL UNIQUE REFERENCES marketplace_order (id),
    listing_id uuid NOT NULL REFERENCES listing (id),
    buyer_id   uuid NOT NULL REFERENCES app_user (id),
    stars      smallint NOT NULL CHECK (stars BETWEEN 1 AND 5),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_rating_listing ON order_rating (listing_id);

CREATE TRIGGER trg_ledger_no_update BEFORE UPDATE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_ledger_no_delete BEFORE DELETE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_rating_no_update BEFORE UPDATE ON order_rating
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
CREATE TRIGGER trg_rating_no_delete BEFORE DELETE ON order_rating
    FOR EACH ROW EXECUTE FUNCTION reject_mutation();
