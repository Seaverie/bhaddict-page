ALTER TABLE order_refund_request ADD COLUMN max_amount TEXT CHECK(CAST(max_amount AS NUMERIC) >= 0);

CREATE TABLE shipment (
    id TEXT PRIMARY KEY,
    order_id TEXT NOT NULL UNIQUE REFERENCES store_order(id),
    carrier varchar(100) NOT NULL,
    tracking_number varchar(100) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('SHIPPED','OUT_FOR_DELIVERY','DELIVERED','DELIVERY_FAILED','RETURN_TO_SENDER')),
    return_cause varchar(24) CHECK (return_cause IN ('CUSTOMER_REFUSED','CUSTOMER_UNREACHABLE','SHOP_FAULT','CARRIER_FAULT')),
    created_at INTEGER NOT NULL,
    delivered_at INTEGER,
    UNIQUE(carrier, tracking_number)
);

CREATE TABLE shipment_event (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    shipment_id TEXT NOT NULL REFERENCES shipment(id),
    status varchar(20) NOT NULL,
    detail varchar(250) NOT NULL,
    actor_id TEXT NOT NULL REFERENCES account(id),
    created_at INTEGER NOT NULL
);
CREATE INDEX shipment_event_shipment_idx ON shipment_event(shipment_id, id);

CREATE TABLE cod_collection (
    order_id TEXT PRIMARY KEY REFERENCES store_order(id),
    reference varchar(100) NOT NULL UNIQUE,
    amount TEXT NOT NULL CHECK(CAST(amount AS NUMERIC) > 0),
    currency varchar(3) NOT NULL,
    actor_id TEXT NOT NULL REFERENCES account(id),
    collected_at INTEGER NOT NULL
);

CREATE TABLE parcel_inspection (
    id TEXT PRIMARY KEY,
    shipment_id TEXT NOT NULL REFERENCES shipment(id),
    request_key varchar(100) NOT NULL,
    actor_id TEXT NOT NULL REFERENCES account(id),
    created_at INTEGER NOT NULL,
    UNIQUE(shipment_id, request_key)
);
CREATE TABLE parcel_inspection_item (
    inspection_id TEXT NOT NULL REFERENCES parcel_inspection(id),
    order_item_id TEXT NOT NULL REFERENCES order_item(id),
    quantity integer NOT NULL CHECK(quantity > 0),
    condition varchar(12) NOT NULL CHECK(condition IN ('SELLABLE','DAMAGED','MISSING')),
    PRIMARY KEY(inspection_id, order_item_id, condition)
);
