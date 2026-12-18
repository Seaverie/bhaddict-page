CREATE TABLE khqr_payment (
    order_id TEXT PRIMARY KEY REFERENCES store_order(id),
    qr_payload text NOT NULL,
    md5 char(32) NOT NULL UNIQUE,
    expected_account varchar(64) NOT NULL,
    issued_at INTEGER NOT NULL,
    next_poll_at INTEGER,
    reconcile_until INTEGER NOT NULL,
    poll_count integer NOT NULL DEFAULT 0,
    lease_id TEXT,
    lease_until INTEGER,
    CHECK((lease_id IS NULL) = (lease_until IS NULL))
);
CREATE INDEX khqr_payment_due_idx ON khqr_payment(next_poll_at,order_id) WHERE next_poll_at IS NOT NULL;

CREATE TABLE payment_receipt (
    transaction_hash char(64) PRIMARY KEY,
    order_id TEXT NOT NULL REFERENCES store_order(id),
    amount TEXT NOT NULL CHECK(CAST(amount AS NUMERIC) > 0),
    currency varchar(3) NOT NULL CHECK(currency IN ('USD','KHR')),
    recipient varchar(64) NOT NULL,
    provider_created_at INTEGER,
    provider_acknowledged_at INTEGER,
    observed_at INTEGER NOT NULL,
    disposition varchar(10) NOT NULL CHECK(disposition IN ('ACCEPTED','REFUND'))
);
CREATE UNIQUE INDEX payment_receipt_order_paid_idx ON payment_receipt(order_id) WHERE disposition = 'ACCEPTED';

CREATE TABLE payment_review (
    id TEXT PRIMARY KEY,
    order_id TEXT NOT NULL REFERENCES store_order(id),
    reason varchar(40) NOT NULL,
    transaction_hash char(64),
    amount TEXT,
    currency varchar(3),
    recipient varchar(64),
    provider_created_at INTEGER,
    provider_acknowledged_at INTEGER,
    observed_at INTEGER NOT NULL,
    resolved_at INTEGER,
    resolution varchar(12) CHECK(resolution IN ('CONFIRM','REFUND','REJECT')),
    operator_id TEXT REFERENCES account(id),
    resolution_reason varchar(250),
    UNIQUE(order_id, transaction_hash)
);
CREATE UNIQUE INDEX payment_review_one_open ON payment_review(order_id) WHERE resolved_at IS NULL;

CREATE TABLE bakong_credential (
    id integer PRIMARY KEY CHECK(id = 1),
    token_encrypted text,
    token_expires_at INTEGER,
    force_renew boolean NOT NULL DEFAULT false,
    next_attempt_at INTEGER NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000 AS INTEGER)),
    lease_id TEXT,
    lease_until INTEGER
);
INSERT INTO bakong_credential(id) VALUES (1);

CREATE TABLE operational_alert (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    kind varchar(40) NOT NULL,
    message varchar(250) NOT NULL,
    created_at INTEGER NOT NULL
);
