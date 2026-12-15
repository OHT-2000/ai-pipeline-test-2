-- FEAT-004 access control (DB-002, DB-007, DB-021).
-- Forward-only and additive.

CREATE INDEX idx_user_role_granted_by ON user_role (granted_by);

CREATE TABLE category (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slug       citext NOT NULL UNIQUE,
    name       varchar(80) NOT NULL,
    sort_order integer NOT NULL DEFAULT 0,
    active     boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_category_slug CHECK (slug ~ '^[a-z0-9]+(?:-[a-z0-9]+)*$'),
    CONSTRAINT chk_category_name CHECK (char_length(btrim(name)) BETWEEN 1 AND 80),
    CONSTRAINT chk_category_sort CHECK (sort_order >= 0)
);
CREATE INDEX idx_category_order ON category (active DESC, sort_order, name);

-- FEAT-005 owns the listing table. The function lets FEAT-004 reject deletion
-- before that table exists and keeps working once it does.
CREATE OR REPLACE FUNCTION category_has_listings(p_category_id uuid) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    IF to_regclass('public.listing') IS NULL THEN
        RETURN false;
    END IF;
    RETURN EXISTS (SELECT 1 FROM listing WHERE listing.category_id = p_category_id);
END;
$$;
