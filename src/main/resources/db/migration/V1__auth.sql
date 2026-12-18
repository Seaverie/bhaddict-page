CREATE TABLE account (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL UNIQUE,
    password_hash varchar(100) NOT NULL,
    role varchar(20) NOT NULL CHECK (role IN ('CUSTOMER', 'STAFF', 'ADMIN')),
    verified_phone varchar(16),
    token_version bigint NOT NULL DEFAULT 0
);

CREATE TABLE refresh_session (
    token_hash varchar(64) PRIMARY KEY,
    account_id uuid NOT NULL REFERENCES account(id),
    family_id uuid NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at timestamptz,
    revoked_at timestamptz
);
CREATE INDEX refresh_session_account_idx ON refresh_session (account_id);
CREATE INDEX refresh_session_family_idx ON refresh_session (family_id);

CREATE TABLE auth_challenge (
    id uuid PRIMARY KEY,
    purpose varchar(20) NOT NULL CHECK (purpose IN ('PHONE', 'GUEST_PHONE', 'RESET')),
    target varchar(254) NOT NULL,
    account_id uuid REFERENCES account(id),
    guest_binding varchar(64),
    secret_hash varchar(64) NOT NULL,
    proof_hash varchar(64) UNIQUE,
    expires_at timestamptz NOT NULL,
    verified_at timestamptz,
    consumed_at timestamptz,
    attempts integer NOT NULL CHECK (attempts BETWEEN 0 AND 5),
    CHECK ((purpose = 'GUEST_PHONE' AND guest_binding IS NOT NULL AND account_id IS NULL)
        OR (purpose <> 'GUEST_PHONE' AND guest_binding IS NULL AND account_id IS NOT NULL))
);
