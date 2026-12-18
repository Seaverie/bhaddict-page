ALTER TABLE account ADD COLUMN email_lookup varchar(64);
ALTER TABLE account ADD COLUMN phone_lookup varchar(64);
CREATE UNIQUE INDEX account_email_lookup_idx ON account(email_lookup);
CREATE INDEX account_phone_lookup_idx ON account(phone_lookup);
ALTER TABLE coupon_claim ADD COLUMN shopper_lookup_version integer NOT NULL DEFAULT 0;
