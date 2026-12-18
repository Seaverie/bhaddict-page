CREATE TABLE shopping_cart (
    id TEXT PRIMARY KEY,
    account_id TEXT UNIQUE REFERENCES account(id),
    guest_hash varchar(64) UNIQUE,
    created_at INTEGER NOT NULL,
    CHECK ((account_id IS NULL) <> (guest_hash IS NULL))
);

CREATE TABLE shopping_cart_item (
    id TEXT PRIMARY KEY,
    cart_id TEXT NOT NULL REFERENCES shopping_cart(id) ON DELETE CASCADE,
    variant_id TEXT NOT NULL REFERENCES product_variant(id),
    quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 99),
    UNIQUE(cart_id, variant_id)
);

CREATE TABLE wishlist_item (
    id TEXT PRIMARY KEY,
    account_id TEXT NOT NULL REFERENCES account(id),
    product_id TEXT NOT NULL REFERENCES product(id),
    created_at INTEGER NOT NULL,
    UNIQUE(account_id, product_id)
);
CREATE INDEX wishlist_owner_idx ON wishlist_item(account_id, created_at, id);
