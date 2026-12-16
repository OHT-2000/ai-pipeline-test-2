-- FEAT-007: bidding lifecycle for the auction created by V004 (DB-012) plus bids (DB-013).
-- Forward-only and additive. No backfill: auctions without bids keep current_high_bid_id null.
-- scheduled_job_run (DB-027) is owned by V001 and is reused unchanged by the close job.

CREATE TABLE bid (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id   uuid NOT NULL REFERENCES auction (listing_id) ON DELETE CASCADE,
    bidder_id    uuid NOT NULL REFERENCES app_user (id),
    amount_minor bigint NOT NULL CHECK (amount_minor BETWEEN 1 AND 100000000),
    status       text NOT NULL DEFAULT 'ACTIVE'
                 CHECK (status IN ('ACTIVE','OUTBID','WON','LOST')),
    placed_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_bid_amount UNIQUE (listing_id, amount_minor)
);
CREATE INDEX idx_bid_history ON bid (listing_id, placed_at DESC);
CREATE INDEX idx_bid_bidder ON bid (bidder_id, placed_at DESC);
CREATE UNIQUE INDEX uq_bid_one_active ON bid (listing_id) WHERE status = 'ACTIVE';

ALTER TABLE auction
    ADD CONSTRAINT fk_auction_high_bid FOREIGN KEY (current_high_bid_id) REFERENCES bid (id);

-- Price the auction actually closed at (winning bid or buy-now price). Kept apart from
-- current_high_bid_id so a buy-now sale is not reported as the superseded high bid.
ALTER TABLE auction
    ADD COLUMN final_price_minor bigint CHECK (final_price_minor BETWEEN 1 AND 100000000);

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
