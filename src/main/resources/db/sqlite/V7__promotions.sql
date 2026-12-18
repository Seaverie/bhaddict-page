CREATE TABLE promotion (
    id TEXT PRIMARY KEY,
    name varchar(120) NOT NULL,
    kind varchar(8) NOT NULL CHECK (kind IN ('FIXED', 'PERCENT')),
    amount TEXT NOT NULL CHECK (CAST(amount AS NUMERIC) > 0 AND (kind = 'FIXED' OR CAST(amount AS NUMERIC) <= 100)),
    minimum_usd TEXT NOT NULL CHECK(CAST(minimum_usd AS NUMERIC) >= 0),
    starts_at INTEGER NOT NULL,
    ends_at INTEGER NOT NULL CHECK(ends_at > starts_at),
    active boolean NOT NULL
);

CREATE TABLE coupon (
    id TEXT PRIMARY KEY,
    promotion_id TEXT NOT NULL REFERENCES promotion(id),
    code varchar(40) NOT NULL UNIQUE,
    total_limit integer CHECK(total_limit > 0),
    shopper_limit integer CHECK(shopper_limit > 0),
    active boolean NOT NULL
);

CREATE TABLE coupon_claim (
    order_id TEXT PRIMARY KEY,
    coupon_id TEXT NOT NULL REFERENCES coupon(id),
    shopper_hash varchar(64) NOT NULL,
    status varchar(8) NOT NULL CHECK(status IN ('HELD','USED','RELEASED')),
    discount_usd TEXT NOT NULL CHECK(CAST(discount_usd AS NUMERIC) >= 0)
);
CREATE INDEX coupon_claim_active_idx ON coupon_claim(coupon_id, shopper_hash) WHERE status IN ('HELD','USED');
