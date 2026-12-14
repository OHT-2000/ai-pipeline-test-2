-- FEAT-003 identity schema (DB-001..DB-006).
-- Forward-only and additive; no backfill.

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

-- Anonymous platform endpoints use this stable tombstone for idempotency records.
-- It is not an active account, has no credentials and cannot sign in.
INSERT INTO app_user (id, email, password_hash, display_name, status, anonymized_at)
VALUES ('00000000-0000-0000-0000-000000000000', 'deleted+system-idempotency@invalid', NULL,
        'Deleted user', 'DELETED', now())
ON CONFLICT (id) DO NOTHING;

CREATE TABLE user_role (
    user_id    uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role       text NOT NULL CHECK (role IN ('SELLER','MODERATOR','ADMIN')),
    granted_by uuid REFERENCES app_user (id),
    granted_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role)
);
CREATE INDEX idx_user_role_role ON user_role (role);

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

CREATE TABLE password_reset_token (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash bytea NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_reset_expiry ON password_reset_token (expires_at);

CREATE TABLE login_attempt (
    id           bigserial PRIMARY KEY,
    user_id      uuid REFERENCES app_user (id) ON DELETE SET NULL,
    email_hash   text NOT NULL,
    ip_hash      text,
    success      boolean NOT NULL,
    attempted_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_login_attempt_lockout ON login_attempt (email_hash, attempted_at DESC);

ALTER TABLE audit_log
    ADD CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES app_user (id) ON DELETE SET NULL;

ALTER TABLE idempotency_key
    ADD CONSTRAINT fk_idempotency_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;
