-- FEAT-006 public catalog search and filters.
-- Forward-only and additive.

ALTER TABLE listing ADD COLUMN search_vector tsvector
    GENERATED ALWAYS AS (
        setweight(to_tsvector('simple', coalesce(title, '')), 'A')
        || setweight(to_tsvector('simple', coalesce(description, '')), 'B')
    ) STORED;

CREATE INDEX idx_listing_search ON listing USING GIN (search_vector);
CREATE INDEX idx_listing_catalog_published ON listing (published_at DESC, id DESC)
    WHERE status = 'ACTIVE';
CREATE INDEX idx_listing_catalog_price ON listing (price_minor, id)
    WHERE status = 'ACTIVE' AND sale_mode = 'FIXED_PRICE';
CREATE INDEX idx_auction_catalog_ending ON auction (ends_at, listing_id)
    WHERE status IN ('SCHEDULED', 'OPEN');
