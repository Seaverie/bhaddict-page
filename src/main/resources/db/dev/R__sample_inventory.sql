WITH seeded AS (
    UPDATE inventory_balance b SET on_hand = 12
    WHERE b.variant_id IN ('b0030000-0000-4000-8000-000000000001', 'b0030000-0000-4000-8000-000000000002')
      AND b.on_hand = 0 AND b.reserved = 0
      AND NOT EXISTS (SELECT 1 FROM inventory_movement m WHERE m.variant_id = b.variant_id)
    RETURNING b.variant_id
)
INSERT INTO inventory_movement(variant_id,kind,on_hand_delta,reserved_delta,reason,created_at)
SELECT variant_id,'ADJUST',12,0,'Development sample inventory',now() FROM seeded;
