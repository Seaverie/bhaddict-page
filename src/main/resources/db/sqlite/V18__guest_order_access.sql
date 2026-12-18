ALTER TABLE store_order ADD COLUMN guest_previous_hash varchar(64);
ALTER TABLE store_order ADD COLUMN guest_previous_until INTEGER;
