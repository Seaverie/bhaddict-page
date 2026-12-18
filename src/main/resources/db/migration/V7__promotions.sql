CREATE TABLE promotion (
    id uuid PRIMARY KEY,
    name varchar(120) NOT NULL,
    kind varchar(8) NOT NULL CHECK (kind IN ('FIXED', 'PERCENT')),
    amount numeric(12,2) NOT NULL CHECK (amount > 0 AND (kind = 'FIXED' OR amount <= 100)),
    minimum_usd numeric(12,2) NOT NULL CHECK (minimum_usd >= 0),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL CHECK (ends_at > starts_at),
    active boolean NOT NULL
);

CREATE TABLE coupon (
    id uuid PRIMARY KEY,
    promotion_id uuid NOT NULL REFERENCES promotion(id),
    code varchar(40) NOT NULL UNIQUE,
    total_limit integer CHECK(total_limit > 0),
    shopper_limit integer CHECK(shopper_limit > 0),
    active boolean NOT NULL
);

CREATE TABLE coupon_claim (
    order_id uuid PRIMARY KEY,
    coupon_id uuid NOT NULL REFERENCES coupon(id),
    shopper_hash varchar(64) NOT NULL,
    status varchar(8) NOT NULL CHECK(status IN ('HELD','USED','RELEASED')),
    discount_usd numeric(12,2) NOT NULL CHECK(discount_usd >= 0)
);
CREATE INDEX coupon_claim_active_idx ON coupon_claim(coupon_id, shopper_hash) WHERE status IN ('HELD','USED');
