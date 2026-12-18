CREATE TABLE review (
    id uuid PRIMARY KEY,
    order_item_id uuid NOT NULL UNIQUE REFERENCES order_item(id),
    order_id uuid NOT NULL REFERENCES store_order(id),
    product_id uuid NOT NULL REFERENCES product(id),
    rating integer NOT NULL CHECK(rating BETWEEN 1 AND 5),
    body varchar(2000) NOT NULL,
    state varchar(12) NOT NULL CHECK(state IN ('PENDING','PUBLISHED','REJECTED','REMOVED')),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    moderator_id uuid REFERENCES account(id),
    moderation_note varchar(250)
);
CREATE INDEX review_published_product_idx ON review(product_id, created_at DESC, id) WHERE state = 'PUBLISHED';
