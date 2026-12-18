CREATE TABLE exchange_rate (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    khr_per_usd numeric(12,4) NOT NULL CHECK(khr_per_usd > 0),
    actor_id uuid REFERENCES account(id),
    created_at timestamptz NOT NULL DEFAULT now()
);
INSERT INTO exchange_rate(khr_per_usd) VALUES (4000);

CREATE TABLE delivery_rate (
    zone varchar(16) PRIMARY KEY CHECK(zone IN ('PHNOM_PENH','PROVINCES')),
    amount_usd numeric(12,2) NOT NULL CHECK(amount_usd > 0)
);
INSERT INTO delivery_rate(zone, amount_usd) VALUES ('PHNOM_PENH', 1.50), ('PROVINCES', 2.50);
CREATE SEQUENCE order_number_seq;

CREATE TABLE invoice_counter (
    year integer PRIMARY KEY,
    last_value integer NOT NULL CHECK(last_value BETWEEN 1 AND 999999)
);

CREATE TABLE store_order (
    id uuid PRIMARY KEY,
    number varchar(25) NOT NULL UNIQUE,
    account_id uuid REFERENCES account(id),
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
    khr_per_usd numeric(12,4) NOT NULL,
    subtotal_usd numeric(12,2) NOT NULL,
    discount_usd numeric(12,2) NOT NULL,
    delivery_usd numeric(12,2) NOT NULL,
    total_usd numeric(12,2) NOT NULL,
    payable numeric(16,2) NOT NULL,
    rounding_adjustment numeric(18,6) NOT NULL,
    shipping_address text NOT NULL,
    stock_hold_id uuid NOT NULL UNIQUE REFERENCES stock_hold(id),
    created_at timestamptz NOT NULL,
    payment_expires_at timestamptz,
    customer_cancelled_at timestamptz,
    invoice_number varchar(20) UNIQUE,
    invoice_issued_at timestamptz,
    UNIQUE(checkout_scope, idempotency_key),
    CHECK((account_id IS NULL) <> (guest_access_hash IS NULL)),
    CHECK(discount_usd BETWEEN 0 AND subtotal_usd AND subtotal_usd - discount_usd + delivery_usd = total_usd),
    CHECK((invoice_number IS NULL) = (invoice_issued_at IS NULL)),
    CHECK(payable > 0)
);
CREATE INDEX store_order_account_idx ON store_order(account_id, created_at DESC, id);
CREATE INDEX store_order_awaiting_idx ON store_order(payment_expires_at, id) WHERE status = 'AWAITING_PAYMENT';

CREATE TABLE order_item (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES store_order(id),
    variant_id uuid NOT NULL REFERENCES product_variant(id),
    sku varchar(64) NOT NULL,
    name_en varchar(160) NOT NULL,
    name_km varchar(160) NOT NULL,
    quantity integer NOT NULL CHECK(quantity > 0),
    unit_usd numeric(12,2) NOT NULL CHECK(unit_usd > 0),
    UNIQUE(order_id, variant_id)
);

CREATE TABLE order_status_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES store_order(id),
    status varchar(24) NOT NULL,
    actor_id uuid REFERENCES account(id),
    reason varchar(250) NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE INDEX order_status_event_order_idx ON order_status_event(order_id, id);

CREATE TABLE order_refund_request (
    order_id uuid PRIMARY KEY REFERENCES store_order(id),
    reason varchar(250) NOT NULL,
    created_at timestamptz NOT NULL
);
