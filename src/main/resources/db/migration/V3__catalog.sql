CREATE TABLE catalog_term (
    id uuid PRIMARY KEY,
    kind varchar(12) NOT NULL CHECK (kind IN ('CATEGORY','BRAND','COLLECTION','SIZE','COLOR','SIZE_GUIDE')),
    slug varchar(100) NOT NULL,
    name_en varchar(160) NOT NULL,
    name_km varchar(160) NOT NULL,
    details_en text,
    details_km text,
    active boolean NOT NULL DEFAULT true,
    UNIQUE(kind, slug)
);

CREATE TABLE product (
    id uuid PRIMARY KEY,
    slug varchar(100) NOT NULL UNIQUE,
    name_en varchar(160) NOT NULL,
    name_km varchar(160) NOT NULL,
    description_en text NOT NULL,
    description_km text NOT NULL,
    brand_id uuid REFERENCES catalog_term(id),
    size_guide_id uuid REFERENCES catalog_term(id),
    active boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL
);

CREATE TABLE product_category (
    product_id uuid NOT NULL REFERENCES product(id),
    term_id uuid NOT NULL REFERENCES catalog_term(id),
    PRIMARY KEY(product_id, term_id)
);
CREATE INDEX product_category_term_idx ON product_category(term_id, product_id);

CREATE TABLE product_collection (
    product_id uuid NOT NULL REFERENCES product(id),
    term_id uuid NOT NULL REFERENCES catalog_term(id),
    PRIMARY KEY(product_id, term_id)
);
CREATE INDEX product_collection_term_idx ON product_collection(term_id, product_id);

CREATE TABLE product_variant (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES product(id),
    size_id uuid NOT NULL REFERENCES catalog_term(id),
    color_id uuid NOT NULL REFERENCES catalog_term(id),
    sku varchar(64) NOT NULL UNIQUE,
    price_usd numeric(12,2) NOT NULL CHECK (price_usd > 0),
    active boolean NOT NULL DEFAULT true,
    UNIQUE(product_id, size_id, color_id)
);
CREATE INDEX product_active_idx ON product(created_at DESC, id) WHERE active;
CREATE INDEX product_variant_filter_idx ON product_variant(size_id, color_id, price_usd, product_id) WHERE active;

CREATE TABLE product_image (
    id uuid PRIMARY KEY,
    product_id uuid NOT NULL REFERENCES product(id),
    object_key varchar(150) NOT NULL UNIQUE,
    content_type varchar(30) NOT NULL,
    alt_en varchar(160) NOT NULL,
    alt_km varchar(160) NOT NULL,
    status varchar(12) NOT NULL CHECK(status IN ('PENDING','READY','REMOVED')),
    created_at timestamptz NOT NULL
);
CREATE INDEX product_image_product_idx ON product_image(product_id, status, created_at, id);
