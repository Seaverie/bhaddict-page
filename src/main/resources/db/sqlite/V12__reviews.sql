CREATE TABLE review (
    id TEXT PRIMARY KEY,
    order_item_id TEXT NOT NULL UNIQUE REFERENCES order_item(id),
    order_id TEXT NOT NULL REFERENCES store_order(id),
    product_id TEXT NOT NULL REFERENCES product(id),
    rating integer NOT NULL CHECK(rating BETWEEN 1 AND 5),
    body varchar(2000) NOT NULL,
    state varchar(12) NOT NULL CHECK(state IN ('PENDING','PUBLISHED','REJECTED','REMOVED')),
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    moderator_id TEXT REFERENCES account(id),
    moderation_note varchar(250)
);
CREATE INDEX review_published_product_idx ON review(product_id, created_at DESC, id) WHERE state = 'PUBLISHED';
