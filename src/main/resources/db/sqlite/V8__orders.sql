CREATE TABLE exchange_rate (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    khr_per_usd TEXT NOT NULL CHECK(CAST(khr_per_usd AS NUMERIC) > 0),
    actor_id TEXT REFERENCES account(id),
    created_at INTEGER NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000 AS INTEGER))
);
INSERT INTO exchange_rate(khr_per_usd) VALUES (4000);

CREATE TABLE delivery_rate (
    zone varchar(16) PRIMARY KEY CHECK(zone IN ('PHNOM_PENH','PROVINCES')),
    amount_usd TEXT NOT NULL CHECK(CAST(amount_usd AS NUMERIC) > 0)
);
INSERT INTO delivery_rate(zone, amount_usd) VALUES ('PHNOM_PENH', 1.50), ('PROVINCES', 2.50);
CREATE TABLE order_number_seq (id INTEGER PRIMARY KEY CHECK(id = 1), value INTEGER NOT NULL);
INSERT INTO order_number_seq(id, value) VALUES (1, 0);

CREATE TABLE invoice_counter (
    year integer PRIMARY KEY,
    last_value integer NOT NULL CHECK(last_value BETWEEN 1 AND 999999)
);

CREATE TABLE store_order (
    id TEXT PRIMARY KEY,
    number varchar(25) NOT NULL UNIQUE,
    account_id TEXT REFERENCES account(id),
    guest_access_hash varchar(64),
    checkout_scope varchar(64) NOT NULL,
    idempotency_key varchar(100) NOT NULL,
    request_hash varchar(64) NOT NULL,
    status varchar(24) NOT NULL CHECK(status IN ('AWAITING_PAYMENT','CONFIRMED','PREPARING','SHIPPED','OUT_FOR_DELIVERY',
        'DELIVERED','DELIVERY_FAILED','RETURN_TO_SENDER','CANCELLED','EXPIRED','REVIEW_REQUIRED','REJECTED')),
    payment_method varchar(8) NOT NULL CHECK(payment_method IN ('KHQR','COD')),
    payment_state varchar(24) NOT NULL CHECK(payment_state IN ('PENDING','FINAL_CHECK','COD_DUE','COD_UNCOLLECTED',
        'PAID','EXPIRED','CANCELLED','REVIEW_REQUIRED','REJECTED','REFUND_PENDING','PARTIALLY_REFUNDED','REFUNDED')),
    currency varchar(3) NOT NULL CHECK(currency IN ('USD','KHR')),
    exchange_rate_id bigint NOT NULL REFERENCES exchange_rate(id),
    khr_per_usd TEXT NOT NULL,
    subtotal_usd TEXT NOT NULL,
    discount_usd TEXT NOT NULL,
    delivery_usd TEXT NOT NULL,
    total_usd TEXT NOT NULL,
    payable TEXT NOT NULL,
    rounding_adjustment TEXT NOT NULL,
    shipping_address text NOT NULL,
    stock_hold_id TEXT NOT NULL UNIQUE REFERENCES stock_hold(id),
    created_at INTEGER NOT NULL,
    payment_expires_at INTEGER,
    customer_cancelled_at INTEGER,
    invoice_number varchar(20) UNIQUE,
    invoice_issued_at INTEGER,
    UNIQUE(checkout_scope, idempotency_key),
    CHECK((account_id IS NULL) <> (guest_access_hash IS NULL)),
    CHECK(CAST(discount_usd AS NUMERIC) BETWEEN 0 AND CAST(subtotal_usd AS NUMERIC)),
    CHECK(round(CAST(subtotal_usd AS NUMERIC) * 100) - round(CAST(discount_usd AS NUMERIC) * 100)
        + round(CAST(delivery_usd AS NUMERIC) * 100) = round(CAST(total_usd AS NUMERIC) * 100)),
    CHECK((invoice_number IS NULL) = (invoice_issued_at IS NULL)),
    CHECK(CAST(payable AS NUMERIC) > 0)
);
CREATE INDEX store_order_account_idx ON store_order(account_id, created_at DESC, id);
CREATE INDEX store_order_awaiting_idx ON store_order(payment_expires_at, id) WHERE status = 'AWAITING_PAYMENT';

CREATE TABLE order_item (
    id TEXT PRIMARY KEY,
    order_id TEXT NOT NULL REFERENCES store_order(id),
    variant_id TEXT NOT NULL REFERENCES product_variant(id),
    sku varchar(64) NOT NULL,
    name_en varchar(160) NOT NULL,
    name_km varchar(160) NOT NULL,
    quantity integer NOT NULL CHECK(quantity > 0),
    unit_usd TEXT NOT NULL CHECK(CAST(unit_usd AS NUMERIC) > 0),
    UNIQUE(order_id, variant_id)
);

CREATE TABLE order_status_event (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    order_id TEXT NOT NULL REFERENCES store_order(id),
    status varchar(24) NOT NULL,
    actor_id TEXT REFERENCES account(id),
    reason varchar(250) NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX order_status_event_order_idx ON order_status_event(order_id, id);

CREATE TABLE order_refund_request (
    order_id TEXT PRIMARY KEY REFERENCES store_order(id),
    reason varchar(250) NOT NULL,
    created_at INTEGER NOT NULL
);
