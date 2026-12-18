ALTER TABLE order_refund_request ADD COLUMN max_amount numeric(16,2) CHECK(max_amount >= 0);

CREATE TABLE shipment (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL UNIQUE REFERENCES store_order(id),
    carrier varchar(100) NOT NULL,
    tracking_number varchar(100) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('SHIPPED','OUT_FOR_DELIVERY','DELIVERED','DELIVERY_FAILED','RETURN_TO_SENDER')),
    return_cause varchar(24) CHECK (return_cause IN ('CUSTOMER_REFUSED','CUSTOMER_UNREACHABLE','SHOP_FAULT','CARRIER_FAULT')),
    created_at timestamptz NOT NULL,
    delivered_at timestamptz,
    UNIQUE(carrier, tracking_number)
);

CREATE TABLE shipment_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shipment_id uuid NOT NULL REFERENCES shipment(id),
    status varchar(20) NOT NULL,
    detail varchar(250) NOT NULL,
    actor_id uuid NOT NULL REFERENCES account(id),
    created_at timestamptz NOT NULL
);
CREATE INDEX shipment_event_shipment_idx ON shipment_event(shipment_id, id);

CREATE TABLE cod_collection (
    order_id uuid PRIMARY KEY REFERENCES store_order(id),
    reference varchar(100) NOT NULL UNIQUE,
    amount numeric(16,2) NOT NULL CHECK(amount > 0),
    currency varchar(3) NOT NULL,
    actor_id uuid NOT NULL REFERENCES account(id),
    collected_at timestamptz NOT NULL
);

CREATE TABLE parcel_inspection (
    id uuid PRIMARY KEY,
    shipment_id uuid NOT NULL REFERENCES shipment(id),
    request_key varchar(100) NOT NULL,
    actor_id uuid NOT NULL REFERENCES account(id),
    created_at timestamptz NOT NULL,
    UNIQUE(shipment_id, request_key)
);
CREATE TABLE parcel_inspection_item (
    inspection_id uuid NOT NULL REFERENCES parcel_inspection(id),
    order_item_id uuid NOT NULL REFERENCES order_item(id),
    quantity integer NOT NULL CHECK(quantity > 0),
    condition varchar(12) NOT NULL CHECK(condition IN ('SELLABLE','DAMAGED','MISSING')),
    PRIMARY KEY(inspection_id, order_item_id, condition)
);
