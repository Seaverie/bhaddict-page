INSERT INTO inventory_movement(variant_id,kind,on_hand_delta,reserved_delta,reason,created_at)
SELECT b.variant_id,'ADJUST',12,0,'Development sample inventory',CAST(unixepoch('subsec') * 1000 AS INTEGER)
FROM inventory_balance b
WHERE b.variant_id IN ('b0030000-0000-4000-8000-000000000001','b0030000-0000-4000-8000-000000000002')
  AND b.on_hand = 0 AND b.reserved = 0
  AND NOT EXISTS (SELECT 1 FROM inventory_movement m WHERE m.variant_id = b.variant_id);

UPDATE inventory_balance SET on_hand = 12
WHERE variant_id IN ('b0030000-0000-4000-8000-000000000001','b0030000-0000-4000-8000-000000000002')
  AND on_hand = 0 AND reserved = 0
  AND (SELECT count(*) FROM inventory_movement WHERE variant_id = inventory_balance.variant_id) = 1
  AND EXISTS (SELECT 1 FROM inventory_movement WHERE variant_id = inventory_balance.variant_id AND reason = 'Development sample inventory');
