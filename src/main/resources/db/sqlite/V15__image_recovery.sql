ALTER TABLE product_image ADD COLUMN cleanup_after INTEGER;
ALTER TABLE product_image ADD COLUMN purged_at INTEGER;
CREATE INDEX product_image_cleanup_idx ON product_image(status, cleanup_after, created_at) WHERE purged_at IS NULL;
