CREATE TABLE khqr_retired_attempt (
    md5 char(32) PRIMARY KEY,
    order_id TEXT NOT NULL REFERENCES store_order(id),
    issued_at INTEGER NOT NULL,
    expired_at INTEGER NOT NULL,
    replaced_at INTEGER NOT NULL
);
CREATE INDEX khqr_retired_attempt_order_idx ON khqr_retired_attempt(order_id);
