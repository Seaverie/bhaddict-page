ALTER TABLE store_order ADD COLUMN guest_previous_hash varchar(64),
    ADD COLUMN guest_previous_until timestamptz;
