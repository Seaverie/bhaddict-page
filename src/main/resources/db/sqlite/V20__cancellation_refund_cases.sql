ALTER TABLE order_refund_request ADD COLUMN currency varchar(3) CHECK (currency IN ('USD','KHR'));

WITH received AS (
    SELECT order_id, amount, currency FROM payment_receipt WHERE disposition = 'ACCEPTED'
    UNION ALL
    SELECT order_id, amount, currency FROM cod_collection
)
UPDATE order_refund_request AS request
SET max_amount = received.amount, currency = received.currency
FROM received, store_order
WHERE request.order_id = received.order_id AND store_order.id = request.order_id
    AND store_order.status = 'CANCELLED'
    AND store_order.payment_state IN ('PAID','REFUND_PENDING','PARTIALLY_REFUNDED','REFUNDED');

UPDATE store_order SET payment_state = 'REFUND_PENDING'
WHERE status = 'CANCELLED' AND payment_state = 'PAID'
    AND EXISTS (SELECT 1 FROM order_refund_request r WHERE r.order_id = store_order.id AND r.currency IS NOT NULL);
