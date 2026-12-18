CREATE TABLE khqr_retired_attempt (
    md5 char(32) PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES store_order(id),
    issued_at timestamptz NOT NULL,
    expired_at timestamptz NOT NULL,
    replaced_at timestamptz NOT NULL
);
CREATE INDEX khqr_retired_attempt_order_idx ON khqr_retired_attempt(order_id);
