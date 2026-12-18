ALTER TABLE account ADD COLUMN phone_verified_at timestamptz;
ALTER TABLE auth_challenge ADD COLUMN reset_phone_lookup varchar(64);
UPDATE account SET phone_verified_at = (
    SELECT MAX(verified_at) FROM auth_challenge
    WHERE account_id = account.id AND purpose = 'PHONE' AND verified_at IS NOT NULL
) WHERE phone_lookup IS NOT NULL;
WITH ranked AS (
    SELECT id, row_number() OVER (PARTITION BY phone_lookup ORDER BY phone_verified_at DESC NULLS LAST, id DESC) AS position
    FROM account WHERE phone_lookup IS NOT NULL
)
UPDATE account SET verified_phone = NULL, phone_lookup = NULL, phone_verified_at = NULL
WHERE id IN (SELECT id FROM ranked WHERE position > 1)
   OR (phone_lookup IS NOT NULL AND phone_verified_at IS NULL);
CREATE UNIQUE INDEX account_verified_phone_owner ON account(phone_lookup);

CREATE TABLE guest_phone_trust (
    credential_hash varchar(64) PRIMARY KEY,
    phone_lookup varchar(64) NOT NULL,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz
);
CREATE INDEX guest_phone_trust_lookup ON guest_phone_trust(phone_lookup) WHERE revoked_at IS NULL;
CREATE INDEX guest_phone_trust_expiry ON guest_phone_trust(expires_at);
CREATE TABLE phone_security_event (
    id uuid PRIMARY KEY,
    event varchar(32) NOT NULL,
    account_id uuid REFERENCES account(id),
    phone_lookup varchar(64) NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE TABLE checkout_phone_guard (scope varchar(72) PRIMARY KEY);
ALTER TABLE store_order ADD COLUMN checkout_phone_lookup varchar(64);
ALTER TABLE store_order ADD COLUMN checkout_ip_lookup varchar(64);
CREATE INDEX checkout_phone_hour ON store_order(checkout_phone_lookup, created_at);
CREATE INDEX checkout_ip_hour ON store_order(checkout_ip_lookup, created_at);
