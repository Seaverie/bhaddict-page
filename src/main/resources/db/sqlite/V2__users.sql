CREATE TABLE customer_profile (
    account_id TEXT PRIMARY KEY REFERENCES account(id),
    display_name varchar(100),
    language varchar(2) NOT NULL CHECK (language IN ('en', 'km'))
);

CREATE TABLE location (
    id TEXT PRIMARY KEY,
    parent_id TEXT REFERENCES location(id),
    level varchar(8) NOT NULL CHECK (level IN ('PROVINCE', 'DISTRICT', 'COMMUNE')),
    code varchar(32) NOT NULL UNIQUE,
    name_en varchar(160) NOT NULL CHECK (length(trim(name_en)) > 0),
    name_km varchar(160) NOT NULL CHECK (length(trim(name_km)) > 0),
    CHECK ((level = 'PROVINCE') = (parent_id IS NULL))
);
CREATE INDEX location_parent_idx ON location(parent_id, code);

CREATE TABLE customer_address (
    id TEXT PRIMARY KEY,
    account_id TEXT NOT NULL REFERENCES account(id),
    commune_id TEXT NOT NULL REFERENCES location(id),
    recipient_name varchar(100) NOT NULL,
    recipient_phone varchar(16) NOT NULL,
    address_line varchar(250) NOT NULL,
    created_at INTEGER NOT NULL
);
CREATE INDEX customer_address_owner_idx ON customer_address(account_id, created_at, id);
