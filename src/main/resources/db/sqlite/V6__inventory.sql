CREATE TABLE inventory_balance (
    variant_id TEXT PRIMARY KEY REFERENCES product_variant(id),
    on_hand integer NOT NULL DEFAULT 0 CHECK(on_hand >= 0),
    reserved integer NOT NULL DEFAULT 0 CHECK(reserved >= 0 AND reserved <= on_hand),
    low_threshold integer NOT NULL DEFAULT 3 CHECK(low_threshold >= 0)
);

INSERT INTO inventory_balance (variant_id) SELECT id FROM product_variant;

CREATE TRIGGER product_variant_inventory AFTER INSERT ON product_variant
BEGIN
    INSERT INTO inventory_balance(variant_id) VALUES (NEW.id);
END;

CREATE TABLE stock_hold (
    id TEXT PRIMARY KEY,
    status varchar(12) NOT NULL CHECK(status IN ('OPEN','COMMITTED','RELEASED','RESTOCKED')),
    expires_at INTEGER NOT NULL
);
CREATE INDEX stock_hold_expiry_idx ON stock_hold(expires_at, id) WHERE status = 'OPEN';

CREATE TABLE stock_hold_item (
    hold_id TEXT NOT NULL REFERENCES stock_hold(id),
    variant_id TEXT NOT NULL REFERENCES inventory_balance(variant_id),
    quantity integer NOT NULL CHECK(quantity > 0),
    PRIMARY KEY(hold_id, variant_id)
);

CREATE TABLE inventory_movement (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    variant_id TEXT NOT NULL REFERENCES inventory_balance(variant_id),
    hold_id TEXT REFERENCES stock_hold(id),
    actor_id TEXT REFERENCES account(id),
    kind varchar(12) NOT NULL CHECK(kind IN ('ADJUST','RESERVE','COMMIT','RELEASE','RESTOCK')),
    on_hand_delta integer NOT NULL,
    reserved_delta integer NOT NULL,
    reason varchar(250) NOT NULL,
    created_at INTEGER NOT NULL,
    CHECK(on_hand_delta <> 0 OR reserved_delta <> 0)
);
CREATE INDEX inventory_movement_variant_idx ON inventory_movement(variant_id, id DESC);

CREATE TABLE low_stock_event (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    variant_id TEXT NOT NULL REFERENCES inventory_balance(variant_id),
    available integer NOT NULL,
    threshold integer NOT NULL,
    created_at INTEGER NOT NULL
);
