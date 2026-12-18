CREATE TABLE inventory_balance (
    variant_id uuid PRIMARY KEY REFERENCES product_variant(id),
    on_hand integer NOT NULL DEFAULT 0 CHECK(on_hand >= 0),
    reserved integer NOT NULL DEFAULT 0 CHECK(reserved >= 0 AND reserved <= on_hand),
    low_threshold integer NOT NULL DEFAULT 3 CHECK(low_threshold >= 0)
);

INSERT INTO inventory_balance (variant_id) SELECT id FROM product_variant;

CREATE FUNCTION create_variant_inventory() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO inventory_balance(variant_id) VALUES (NEW.id);
    RETURN NEW;
END;
$$;

CREATE TRIGGER product_variant_inventory AFTER INSERT ON product_variant
    FOR EACH ROW EXECUTE FUNCTION create_variant_inventory();

CREATE TABLE stock_hold (
    id uuid PRIMARY KEY,
    status varchar(12) NOT NULL CHECK(status IN ('OPEN','COMMITTED','RELEASED','RESTOCKED')),
    expires_at timestamptz NOT NULL
);
CREATE INDEX stock_hold_expiry_idx ON stock_hold(expires_at, id) WHERE status = 'OPEN';

CREATE TABLE stock_hold_item (
    hold_id uuid NOT NULL REFERENCES stock_hold(id),
    variant_id uuid NOT NULL REFERENCES inventory_balance(variant_id),
    quantity integer NOT NULL CHECK(quantity > 0),
    PRIMARY KEY(hold_id, variant_id)
);

CREATE TABLE inventory_movement (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    variant_id uuid NOT NULL REFERENCES inventory_balance(variant_id),
    hold_id uuid REFERENCES stock_hold(id),
    actor_id uuid REFERENCES account(id),
    kind varchar(12) NOT NULL CHECK(kind IN ('ADJUST','RESERVE','COMMIT','RELEASE','RESTOCK')),
    on_hand_delta integer NOT NULL,
    reserved_delta integer NOT NULL,
    reason varchar(250) NOT NULL,
    created_at timestamptz NOT NULL,
    CHECK(on_hand_delta <> 0 OR reserved_delta <> 0)
);
CREATE INDEX inventory_movement_variant_idx ON inventory_movement(variant_id, id DESC);

CREATE TABLE low_stock_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    variant_id uuid NOT NULL REFERENCES inventory_balance(variant_id),
    available integer NOT NULL,
    threshold integer NOT NULL,
    created_at timestamptz NOT NULL
);
