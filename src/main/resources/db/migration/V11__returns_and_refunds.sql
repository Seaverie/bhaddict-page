CREATE TABLE merchandise_return (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES store_order(id),
    order_item_id uuid NOT NULL REFERENCES order_item(id),
    quantity integer NOT NULL CHECK(quantity > 0),
    replacement_variant_id uuid REFERENCES product_variant(id),
    status varchar(20) NOT NULL CHECK(status IN ('REQUESTED','APPROVED','REJECTED','INSPECTED','EXCHANGE_READY','COMPLETED')),
    reason varchar(250) NOT NULL,
    staff_note varchar(250),
    tracking_number varchar(100),
    created_at timestamptz NOT NULL
);
CREATE INDEX merchandise_return_order_idx ON merchandise_return(order_id, created_at, id);
CREATE INDEX merchandise_return_item_idx ON merchandise_return(order_item_id);

CREATE TABLE refund (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES store_order(id),
    return_id uuid REFERENCES merchandise_return(id),
    approval_key varchar(100) NOT NULL,
    amount numeric(16,2) NOT NULL CHECK(amount > 0),
    currency varchar(3) NOT NULL CHECK(currency IN ('USD','KHR')),
    reason varchar(250) NOT NULL,
    approved_by uuid NOT NULL REFERENCES account(id),
    approved_at timestamptz NOT NULL,
    settlement_reference varchar(100) UNIQUE,
    settled_at timestamptz,
    settled_by uuid REFERENCES account(id),
    UNIQUE(order_id, approval_key),
    CHECK((settled_at IS NULL) = (settlement_reference IS NULL))
);
CREATE INDEX refund_order_idx ON refund(order_id, approved_at, id);
