ALTER TABLE account ALTER COLUMN email TYPE text, ALTER COLUMN verified_phone TYPE text;
ALTER TABLE account DROP CONSTRAINT account_email_key;
ALTER TABLE account ADD COLUMN email_lookup varchar(64), ADD COLUMN phone_lookup varchar(64);
CREATE UNIQUE INDEX account_email_lookup_idx ON account(email_lookup);
CREATE INDEX account_phone_lookup_idx ON account(phone_lookup);
ALTER TABLE auth_challenge ALTER COLUMN target TYPE text;
ALTER TABLE customer_profile ALTER COLUMN display_name TYPE text;
ALTER TABLE customer_address ALTER COLUMN recipient_name TYPE text, ALTER COLUMN recipient_phone TYPE text,
    ALTER COLUMN address_line TYPE text;
ALTER TABLE notification_delivery ALTER COLUMN recipient TYPE text;
ALTER TABLE coupon_claim ADD COLUMN shopper_lookup_version integer NOT NULL DEFAULT 0;
ALTER TABLE merchandise_return ALTER COLUMN reason TYPE text, ALTER COLUMN staff_note TYPE text,
    ALTER COLUMN tracking_number TYPE text;
ALTER TABLE refund ALTER COLUMN reason TYPE text;
ALTER TABLE shipment ALTER COLUMN tracking_number TYPE text;
ALTER TABLE shipment_event ALTER COLUMN detail TYPE text;
ALTER TABLE order_status_event ALTER COLUMN reason TYPE text;
ALTER TABLE order_refund_request ALTER COLUMN reason TYPE text;
ALTER TABLE review ALTER COLUMN body TYPE text;
ALTER TABLE khqr_payment ALTER COLUMN expected_account TYPE text;
ALTER TABLE payment_receipt ALTER COLUMN recipient TYPE text;
ALTER TABLE payment_review ALTER COLUMN recipient TYPE text, ALTER COLUMN resolution_reason TYPE text;
